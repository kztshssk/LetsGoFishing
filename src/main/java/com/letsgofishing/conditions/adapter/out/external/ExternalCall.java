package com.letsgofishing.conditions.adapter.out.external;

import com.letsgofishing.conditions.SourceProblem;
import com.letsgofishing.conditions.adapter.out.external.ExternalFailures.Failure;
import com.letsgofishing.conditions.adapter.out.external.ExternalFailures.MalformedResponseException;
import com.letsgofishing.conditions.application.FetchResult;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 外部 API への 1 回の GET。成功も失敗も値（{@link FetchResult}）で返し、ログをここで 1 回だけ出す（error-handling.md「ログ」）。
 *
 * <ul>
 *   <li>成功: INFO（ソース名、件数、かかった時間、座標と期間）
 *   <li>想定内のステータス（潮位表の 404 = 掲載なし）: INFO（ソース名、HTTP ステータス、かかった時間、対象）。本文は読まない
 *   <li>失敗: WARN（ソース名、理由、HTTP ステータス、かかった時間、座標と期間）。応答の本文は出さない
 * </ul>
 *
 * <p>リトライはしない（ADR-0009）。想定外の例外（バグ）は捕まえずにそのまま上げる。3 つの外部 API のクライアントで共有する。
 */
final class ExternalCall {

    private static final Logger log = LoggerFactory.getLogger(ExternalCall.class);

    private final RestClient restClient;
    private final String source;
    private final Duration timeout;
    private final Clock clock;

    /**
     * @param restClient 時間切れを付けた RestClient（{@code ConditionsConfig}）
     * @param source ログに出すソース名
     * @param timeout 設定の時間切れ（本文の途中での打ち切りの判定に使う）
     * @param clock 取得時刻と {@code Retry-After} の基準
     */
    ExternalCall(RestClient restClient, String source, Duration timeout, Clock clock) {
        this.restClient = Objects.requireNonNull(restClient, "restClient must not be null");
        this.source = Objects.requireNonNull(source, "source must not be null");
        this.timeout = Objects.requireNonNull(timeout, "timeout must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    /**
     * GET で取得し、応答の本文を値に変える。2xx 以外のステータスはすべて失敗にする。
     *
     * @param uri 要求の URI
     * @param bodyType 本文を受ける型
     * @param mapper 本文を値に変える。形式の誤りは {@link MalformedResponseException} で知らせる
     * @param count 成功のログに出す件数
     * @param target ログに出す対象（座標と期間など）
     * @return 取得できた値、またはできなかった理由
     */
    <B, T> FetchResult<T> get(
            URI uri, Class<B> bodyType, Function<B, T> mapper, ToIntFunction<T> count, String target) {
        return get(uri, bodyType, mapper, count, target, status -> null);
    }

    /**
     * GET で取得し、応答の本文を値に変える。2xx 以外でも想定内のステータス（潮位表の 404 = 掲載なしなど）は
     * {@code expectedStatus} で値に変え、本文を読まずに INFO を 1 回出す。
     *
     * @param uri 要求の URI
     * @param bodyType 本文を受ける型
     * @param mapper 本文を値に変える。形式の誤りは {@link MalformedResponseException} で知らせる
     * @param count 成功のログに出す件数
     * @param target ログに出す対象（座標と期間など）
     * @param expectedStatus 2xx 以外のステータスを値に変える。想定外のステータスなら null（失敗として分類する）
     * @return 取得できた値（想定内のステータスの値を含む）、またはできなかった理由
     */
    <B, T> FetchResult<T> get(
            URI uri,
            Class<B> bodyType,
            Function<B, T> mapper,
            ToIntFunction<T> count,
            String target,
            IntFunction<@Nullable T> expectedStatus) {
        long start = System.nanoTime();
        // 本文の変換が例外で失敗したとき（catch の側）も、ログに HTTP ステータスを出すため、ラムダの外へ持ち出す
        AtomicReference<@Nullable Integer> status = new AtomicReference<>();
        try {
            Outcome<B, T> outcome = restClient.get().uri(uri).exchange((request, response) -> {
                int code = response.getStatusCode().value();
                status.set(code);
                if (!response.getStatusCode().is2xxSuccessful()) {
                    T expected = expectedStatus.apply(code);
                    if (expected != null) {
                        return new Outcome.ExpectedStatus<B, T>(expected);
                    }
                    return new Outcome.StatusFailure<B, T>(
                            ExternalFailures.ofStatus(code, response.getHeaders(), clock));
                }
                return new Outcome.Body<B, T>(response.bodyTo(bodyType));
            });
            return switch (outcome) {
                case Outcome.StatusFailure<B, T> statusFailure ->
                    failed(statusFailure.failure(), status.get(), start, target, "HTTP status");
                case Outcome.ExpectedStatus<B, T> expectedStatusValue -> {
                    log.info(
                            "External source answered with expected status: source={} httpStatus={} elapsedMillis={} {}",
                            source,
                            status.get(),
                            elapsedMillis(start),
                            target);
                    yield new FetchResult.Fetched<>(expectedStatusValue.value(), ZonedDateTime.now(clock));
                }
                case Outcome.Body<B, T> fetchedBody -> {
                    B body = fetchedBody.body();
                    if (body == null) {
                        throw new MalformedResponseException("response body is empty");
                    }
                    T value = mapper.apply(body);
                    log.info(
                            "External source fetched: source={} count={} elapsedMillis={} {}",
                            source,
                            count.applyAsInt(value),
                            elapsedMillis(start),
                            target);
                    yield new FetchResult.Fetched<>(value, ZonedDateTime.now(clock));
                }
            };
        } catch (RestClientException | MalformedResponseException e) {
            Failure failure = ExternalFailures.ofException(e, Duration.ofNanos(System.nanoTime() - start), timeout);
            return failed(failure, status.get(), start, target, detail(e));
        }
    }

    private <T> FetchResult<T> failed(
            Failure failure, @Nullable Integer status, long start, String target, String detail) {
        SourceProblem problem = failure.problem();
        log.warn(
                "External source failed: source={} problem={} httpStatus={} elapsedMillis={} {} detail={}",
                source,
                problem,
                status == null ? "-" : status,
                elapsedMillis(start),
                target,
                detail);
        return new FetchResult.Failed<>(problem, failure.retryAfter());
    }

    /** 例外の種類だけを出す（ステータスの例外のメッセージには応答の本文が入りうるため）。形式の誤りは自前の説明を出す。 */
    // 原因の連鎖が自分を指すかは同一性で判定する（Throwable は equals を同一性のまま使う）
    @SuppressWarnings("ReferenceEquality")
    private static String detail(Exception e) {
        if (e instanceof MalformedResponseException) {
            // MalformedResponseException は必ず説明を持って作る
            return Objects.requireNonNull(e.getMessage());
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root == e
                ? e.getClass().getSimpleName()
                : e.getClass().getSimpleName() + " caused by " + root.getClass().getSimpleName();
    }

    private static long elapsedMillis(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    /** 応答の本文、想定内のステータスの値、またはステータスでの失敗のどれか 1 つ。 */
    private sealed interface Outcome<B, T> {

        /** 2xx の応答の本文。本文が空なら null（呼び出し側で形式の誤りにする）。 */
        record Body<B, T>(@Nullable B body) implements Outcome<B, T> {}

        /** 想定内のステータス（潮位表の 404 = 掲載なしなど）を変えた値。 */
        record ExpectedStatus<B, T>(T value) implements Outcome<B, T> {}

        /** 想定外のステータスでの失敗。 */
        record StatusFailure<B, T>(Failure failure) implements Outcome<B, T> {}
    }
}
