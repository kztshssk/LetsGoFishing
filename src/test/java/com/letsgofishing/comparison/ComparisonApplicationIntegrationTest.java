package com.letsgofishing.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.TestcontainersConfiguration;
import com.letsgofishing.core.AppTime;
import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.ManageSpotsUseCase;
import com.letsgofishing.spots.SpotDraft;
import com.letsgofishing.spots.SpotType;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/// comparison をアプリ全体として組み立てて確かめる（spot-comparison design「結合テスト」）。
///
/// Testcontainers の PostgreSQL 17 で、既定の設定（同梱の `application.yml`）のままアプリのコンテキストを丸ごと起動する。
/// conditions の 3 つの外部 API の接続先は設定値でループバックの HTTP サーバーに向け、conditions の結合テストと同じ実データの見本
/// （`src/test/resources/conditions/`）を返す。外部のネットワークには出ない。
///
/// 時計は見本の取得日時（2026-12-15 07:54、Asia/Tokyo）に固定する。比較できる日付（今日〜3 日後）が見本の期間
/// （2026-12-15〜2026-12-18）と重なる。
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ComparisonApplicationIntegrationTest {

    private static final String WEATHER_PATH = "/v1/forecast";
    private static final String MARINE_PATH = "/v1/marine";
    private static final String TIDE_PATH = "/kaiyou/data/db/tide/suisan/txt/2026/MR.txt";

    /// 見本の取得日時。
    private static final Instant FIXTURE_FETCHED_AT = Instant.parse("2026-12-14T22:54:00Z");

    private static final Pattern SPOT_NAME = Pattern.compile("<span class=\"spot-name\">([^<]*)</span>");

    private static final FakeUpstream UPSTREAM = FakeUpstream.start();

    @TestBean(name = "clock")
    Clock clock;

    @Autowired
    MockMvcTester mvc;

    @Autowired
    ManageSpotsUseCase manageSpots;

    @Autowired
    JdbcTemplate jdbcTemplate;

    static Clock clock() {
        return Clock.fixed(FIXTURE_FETCHED_AT, AppTime.ZONE);
    }

    @DynamicPropertySource
    static void upstreamUrls(DynamicPropertyRegistry registry) {
        registry.add("letsgofishing.conditions.weather-base-url", UPSTREAM::baseUrl);
        registry.add("letsgofishing.conditions.marine-base-url", UPSTREAM::baseUrl);
        registry.add("letsgofishing.conditions.jma-base-url", UPSTREAM::baseUrl);
    }

    @AfterAll
    static void stopUpstream() {
        UPSTREAM.stop();
    }

    @BeforeEach
    void reset() {
        jdbcTemplate.update("DELETE FROM spot");
        jdbcTemplate.update("DELETE FROM forecast_cache");
        jdbcTemplate.update("DELETE FROM tide_table_cache");
        UPSTREAM.reset();
    }

    // --- 共通レイアウトのナビゲーション（spot-comparison 要件 1.5） ---

    @ParameterizedTest
    @ValueSource(strings = {"/spots", "/spots/new", "/comparison"})
    void どの画面の共通ヘッダーにも釣り場の次に比較画面へのリンクを出す(String uri) {
        assertThat(getOk(uri))
                .containsSubsequence(
                        "<header",
                        "<nav",
                        "<a href=\"/spots\">釣り場</a>",
                        "<a href=\"/comparison\">比較</a>",
                        "</nav>",
                        "</header>");
    }

    // --- 比較対象の一覧（spot-comparison 要件 1.1）と条件データの保存結果の再利用（spot-comparison 要件 11.3） ---

    @Test
    void 比較対象の釣り場2件を名前順の2行で表示し日付を変えた2回目の表示では外部に問い合わせない() {
        // 布良（MR）の近くの、0.01 度に丸めると別の地点になる 2 か所。登録の順と名前の順を逆にする
        registerComparisonTarget("布良漁港", new Coordinates(34.92, 139.83), SpotType.BREAKWATER);
        registerComparisonTarget("相浜の磯", new Coordinates(34.93, 139.84), SpotType.ROCKY);

        String first = getOk("/comparison/table?date=2026-12-15");

        assertThat(spotNames(first)).containsExactly("相浜の磯", "布良漁港");
        assertThat(first).doesNotContain("spot-row-unavailable");
        Map<String, Integer> afterFirst = UPSTREAM.counts();
        // 気象と波は釣り場ごとに 1 回。潮位表は同じ観測地点の年単位なので、並行の要求の重なり方で 1〜2 回になる
        assertThat(afterFirst)
                .containsOnlyKeys(WEATHER_PATH, MARINE_PATH, TIDE_PATH)
                .containsEntry(WEATHER_PATH, 2)
                .containsEntry(MARINE_PATH, 2);

        String second = getOk("/comparison/table?date=2026-12-17");

        assertThat(spotNames(second)).containsExactly("相浜の磯", "布良漁港");
        assertThat(second).doesNotContain("spot-row-unavailable");
        assertThat(UPSTREAM.counts()).isEqualTo(afterFirst);
    }

    private void registerComparisonTarget(String name, Coordinates location, SpotType type) {
        manageSpots.register(new SpotDraft(name, location, type, 180, null, true, null));
    }

    private static List<String> spotNames(String html) {
        return SPOT_NAME.matcher(html).results().map(match -> match.group(1)).toList();
    }

    private String getOk(String uri) {
        MvcTestResult result = mvc.get().uri(uri).exchange();
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    /// 3 つの外部 API の代わりに見本を返すループバックの HTTP サーバー。パスごとに要求の回数を数える。
    private static final class FakeUpstream {

        private final HttpServer server;
        private final ExecutorService executor;
        private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<>();

        private FakeUpstream(HttpServer server, ExecutorService executor) {
            this.server = server;
            this.executor = executor;
        }

        static FakeUpstream start() {
            try {
                HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
                ExecutorService executor = Executors.newCachedThreadPool();
                server.setExecutor(executor);
                FakeUpstream upstream = new FakeUpstream(server, executor);
                upstream.serve(WEATHER_PATH, "open-meteo-forecast.json", "application/json");
                upstream.serve(MARINE_PATH, "open-meteo-marine.json", "application/json");
                upstream.serve(TIDE_PATH, "jma-tide-table-MR-2026.txt", "text/plain; charset=UTF-8");
                // 見本のないパスへの要求も数える（外部への要求が増えていないことを、パスを問わず確かめるため）
                server.createContext("/", exchange -> {
                    try (exchange) {
                        upstream.counts
                                .computeIfAbsent(exchange.getRequestURI().getPath(), key -> new AtomicInteger())
                                .incrementAndGet();
                        exchange.sendResponseHeaders(404, -1);
                    }
                });
                server.start();
                return upstream;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        String baseUrl() {
            return "http://" + server.getAddress().getHostString() + ":"
                    + server.getAddress().getPort();
        }

        Map<String, Integer> counts() {
            Map<String, Integer> snapshot = new ConcurrentHashMap<>();
            counts.forEach((path, count) -> snapshot.put(path, count.get()));
            return snapshot;
        }

        void reset() {
            counts.clear();
        }

        void stop() {
            server.stop(0);
            executor.shutdownNow();
        }

        private void serve(String path, String fixture, String contentType) {
            byte[] body = fixture(fixture);
            server.createContext(path, exchange -> respond(exchange, path, body, contentType));
        }

        private void respond(HttpExchange exchange, String path, byte[] body, String contentType) throws IOException {
            try (exchange) {
                counts.computeIfAbsent(path, key -> new AtomicInteger()).incrementAndGet();
                exchange.getResponseHeaders().add("Content-Type", contentType);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        }

        private static byte[] fixture(String name) {
            try (InputStream in = FakeUpstream.class.getResourceAsStream("/conditions/" + name)) {
                if (in == null) {
                    throw new IllegalStateException("fixture not found: " + name);
                }
                return in.readAllBytes();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
