package com.letsgofishing.comparison.application;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.SpotRow;
import com.letsgofishing.comparison.application.ConditionsSource.ConditionsLookup;
import com.letsgofishing.comparison.domain.ComparedSpot;
import com.letsgofishing.comparison.domain.ComparisonAssembler;
import com.letsgofishing.comparison.domain.DisplaySettings;
import com.letsgofishing.comparison.domain.ScoringParameters;
import com.letsgofishing.comparison.domain.SelectionResolver;
import com.letsgofishing.comparison.domain.TimeSlotSelector;
import com.letsgofishing.comparison.domain.WindRelationRule;
import com.letsgofishing.core.AppTime;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;

/// [CompareSpotsUseCase] の実装。比較対象と条件データを集め、選んだ日付・時間帯で行を組み立てる
/// （spot-comparison 要件 1.1、1.3、1.4、7.4、10.1、11.2、11.3、design「CompareSpotsService」）。
///
/// - 今日（Asia/Tokyo）は [Clock] から求める
/// - 比較対象は名前順のまま表示上限までに絞る。表示しない釣り場の条件データは要求しない
/// - 条件データは、表示する釣り場ごとに比較できる日付の初日〜最終日で 1 回ずつ要求する。日付を切り替えても同じ要求になり、
///   conditions の保存結果で応答される（spot-comparison 要件 11.3）
/// - 要求は要求ごとに作る仮想スレッドで並行に行い、[Semaphore] で同時数を「同時に要求する釣り場数の上限」以下に抑える。
///   conditions の DB 接続と合わせて接続プールに収めるため（spot-comparison design「性能」）
/// - 1 釣り場の条件データを取得できなければ、その行を [SpotRow.Unavailable] にする。出力 port は例外を投げない約束なので、
///   それでも上がった例外は想定外としてそのまま上げる
/// - 待っている間に割り込まれたら、割り込みの状態を戻して [IllegalStateException] にする（想定外の失敗）
///
/// Spring の注釈を付けず、`config` で Bean として生成する。
public class CompareSpotsService implements CompareSpotsUseCase {

    private final SpotSource spotSource;
    private final ConditionsSource conditionsSource;
    private final ComparisonAssembler assembler;
    private final DisplaySettings display;
    private final Clock clock;

    public CompareSpotsService(
            SpotSource spotSource,
            ConditionsSource conditionsSource,
            ScoringParameters parameters,
            DisplaySettings display,
            Clock clock) {
        this.spotSource = Objects.requireNonNull(spotSource, "spotSource must not be null");
        this.conditionsSource = Objects.requireNonNull(conditionsSource, "conditionsSource must not be null");
        Objects.requireNonNull(parameters, "parameters must not be null");
        this.assembler = new ComparisonAssembler(parameters, new WindRelationRule(parameters.windDirection()));
        this.display = Objects.requireNonNull(display, "display must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public Selection resolveSelection(SelectionInput input) {
        Objects.requireNonNull(input, "input must not be null");
        return SelectionResolver.resolve(input, LocalDate.now(clock.withZone(AppTime.ZONE)));
    }

    @Override
    public ComparisonTable compare(Selection selection) {
        Objects.requireNonNull(selection, "selection must not be null");
        List<ComparedSpot> targets = spotSource.findComparisonTargets();
        List<ComparedSpot> shown = targets.subList(0, Math.min(targets.size(), display.maxSpots()));
        int hiddenSpotCount = targets.size() - shown.size();
        List<ZonedDateTime> timeSlots =
                TimeSlotSelector.select(selection.date(), selection.interval(), selection.range(), display);

        List<ConditionsLookup> lookups = lookUp(shown, selection.comparableDates());
        List<SpotRow> rows = new ArrayList<>(shown.size());
        Set<Attribution> attributions = new LinkedHashSet<>();
        for (int i = 0; i < shown.size(); i++) {
            ComparedSpot spot = shown.get(i);
            switch (lookups.get(i)) {
                case ConditionsLookup.Found found -> {
                    rows.add(assembler.assemble(spot, found.snapshot(), selection.date(), timeSlots));
                    attributions.addAll(found.snapshot().attributions());
                }
                case ConditionsLookup.Unavailable unavailable ->
                    rows.add(new SpotRow.Unavailable(spot.name(), spot.type()));
            }
        }
        return new ComparisonTable(selection, timeSlots, rows, hiddenSpotCount, List.copyOf(attributions));
    }

    /// 釣り場ごとの条件データ。`spots` と同じ並び。
    private List<ConditionsLookup> lookUp(List<ComparedSpot> spots, List<LocalDate> comparableDates) {
        LocalDate startDate = comparableDates.getFirst();
        LocalDate endDate = comparableDates.getLast();
        Semaphore permits = new Semaphore(display.maxConcurrentRequests());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<ConditionsLookup>> futures = new ArrayList<>(spots.size());
            for (ComparedSpot spot : spots) {
                futures.add(executor.submit(withLogContext(() -> {
                    permits.acquire();
                    try {
                        return conditionsSource.find(spot.location(), spot.tideStationCode(), startDate, endDate);
                    } finally {
                        permits.release();
                    }
                })));
            }
            List<ConditionsLookup> lookups = new ArrayList<>(futures.size());
            for (Future<ConditionsLookup> future : futures) {
                lookups.add(await(future));
            }
            return lookups;
        }
    }

    /// 呼び出し元のログの文脈（要求 ID など）を、要求の仮想スレッドに引き継ぐ。
    private static <T> Callable<T> withLogContext(Callable<T> task) {
        @Nullable Map<String, String> context = MDC.getCopyOfContextMap();
        return () -> {
            if (context == null) {
                MDC.clear();
            } else {
                MDC.setContextMap(context);
            }
            try {
                return task.call();
            } finally {
                MDC.clear();
            }
        };
    }

    /// 要求の結果を待つ。想定外の例外で終わったなら、[RuntimeException] と [Error] はそのまま、それ以外は
    /// [IllegalStateException] に包んで投げる。
    private static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for conditions", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("conditions lookup failed", cause);
        }
    }
}
