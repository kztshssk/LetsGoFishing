package com.letsgofishing.comparison.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.SpotRow;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import com.letsgofishing.comparison.domain.ComparedSpot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.DailyValues;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.comparison.domain.DisplaySettings;
import com.letsgofishing.comparison.domain.ScoringParameters;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale;
import com.letsgofishing.comparison.domain.TimeSlotSelector;
import com.letsgofishing.core.Coordinates;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/// 比較のユースケースを出力 port のフェイクで確かめる。今日（Asia/Tokyo）での選択の解釈、名前順、0 件、表示上限と残りの件数、
/// 取得できなかった行、釣り場ごとに 1 回だけの 4 日の要求、同時の要求の上限、出典の重複の除去、割り込み
/// （spot-comparison 要件 1.1、1.3、1.4、7.4、10.1、11.2、11.3、design「CompareSpotsService」）。
class CompareSpotsServiceTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    /// 東京では 2026-12-21 の 0:30、UTC ではまだ 2026-12-20。
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-20T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final Duration WAIT = Duration.ofSeconds(10);

    private static final Attribution OPEN_METEO =
            new Attribution("Open-Meteo", URI.create("https://open-meteo.com/"), "CC BY 4.0");
    private static final Attribution JMA = new Attribution("気象庁", URI.create("https://www.jma.go.jp/"), null);
    private static final Attribution NOAA = new Attribution("NOAA", URI.create("https://www.noaa.gov/"), null);

    private final InMemorySpotSource spots = new InMemorySpotSource();
    private final FakeConditionsSource conditions = new FakeConditionsSource();

    @Test
    void 選択は東京の今日を基準に解釈する() {
        Selection selection = service(display(10, 3)).resolveSelection(new SelectionInput(null, null, null));

        assertThat(selection.comparableDates())
                .containsExactly(TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3));
        assertThat(selection.date()).isEqualTo(TODAY.plusDays(1));
        assertThat(selection.invalidFields()).isEmpty();
    }

    @Test
    void 比較対象の名前順のまま行を並べ選んだ日付と時間帯で組み立てる() {
        ComparedSpot a = spot("相浜", 1);
        ComparedSpot b = spot("布良", 2);
        ComparedSpot c = spot("館山", 3);
        spots.with(a, b, c);
        conditions
                .willReturn(a.location(), found(OPEN_METEO))
                .willReturn(b.location(), found(OPEN_METEO))
                .willReturn(c.location(), found(OPEN_METEO));
        DisplaySettings display = display(10, 3);
        CompareSpotsService service = service(display);
        Selection selection = service.resolveSelection(new SelectionInput("2026-12-23", "3h", "all"));

        ComparisonTable table = service.compare(selection);

        assertThat(table.selection()).isEqualTo(selection);
        assertThat(table.timeSlots())
                .isEqualTo(TimeSlotSelector.select(
                        LocalDate.of(2026, 12, 23), TimeInterval.EVERY_THREE_HOURS, TimeRange.ALL_DAY, display));
        assertThat(table.rows()).extracting(SpotRow::spotName).containsExactly("相浜", "布良", "館山");
        assertThat(table.rows()).allSatisfy(row -> assertThat(row).isInstanceOf(SpotRow.Compared.class));
        assertThat(table.rows())
                .allSatisfy(row -> assertThat(((SpotRow.Compared) row).cells()).hasSize(8));
        assertThat(table.hiddenSpotCount()).isZero();
        assertThat(spots.calls()).isEqualTo(1);
    }

    @Test
    void 比較対象が0件なら行も出典もなく条件データを要求しない() {
        CompareSpotsService service = service(display(10, 3));

        ComparisonTable table = service.compare(service.resolveSelection(new SelectionInput(null, null, null)));

        assertThat(table.rows()).isEmpty();
        assertThat(table.hiddenSpotCount()).isZero();
        assertThat(table.attributions()).isEmpty();
        assertThat(conditions.callCount()).isZero();
    }

    @Test
    void 表示上限までを表示し残りの件数を数え表示しない釣り場の条件データは要求しない() {
        ComparedSpot a = spot("相浜", 1);
        ComparedSpot b = spot("布良", 2);
        ComparedSpot c = spot("館山", 3);
        ComparedSpot d = spot("波左間", 4);
        spots.with(a, b, c, d);
        conditions.willReturn(a.location(), found(OPEN_METEO)).willReturn(b.location(), found(OPEN_METEO));
        CompareSpotsService service = service(display(2, 3));

        ComparisonTable table = service.compare(service.resolveSelection(new SelectionInput(null, null, null)));

        assertThat(table.rows()).extracting(SpotRow::spotName).containsExactly("相浜", "布良");
        assertThat(table.hiddenSpotCount()).isEqualTo(2);
        assertThat(conditions.calls())
                .extracting(FakeConditionsSource.Call::location)
                .containsExactlyInAnyOrder(a.location(), b.location());
    }

    @Test
    void 条件データを取得できなかった釣り場は取得できなかった行にし他の釣り場は比較する() {
        ComparedSpot a = spot("相浜", 1);
        ComparedSpot b = new ComparedSpot("布良", location(2), SpotType.ROCKY, 180, null);
        ComparedSpot c = spot("館山", 3);
        spots.with(a, b, c);
        conditions
                .willReturn(a.location(), found(OPEN_METEO))
                .willReturn(b.location(), new ConditionsSource.ConditionsLookup.Unavailable())
                .willReturn(c.location(), found(JMA));
        CompareSpotsService service = service(display(10, 3));

        ComparisonTable table = service.compare(service.resolveSelection(new SelectionInput(null, null, null)));

        assertThat(table.rows()).hasSize(3);
        assertThat(table.rows().get(0)).isInstanceOf(SpotRow.Compared.class);
        assertThat(table.rows().get(1)).isEqualTo(new SpotRow.Unavailable("布良", SpotType.ROCKY));
        assertThat(table.rows().get(2)).isInstanceOf(SpotRow.Compared.class);
        assertThat(table.attributions()).containsExactly(OPEN_METEO, JMA);
    }

    @Test
    void 釣り場ごとに比較できる日付の4日を1回だけ要求する() {
        ComparedSpot a = new ComparedSpot("相浜", location(1), SpotType.BREAKWATER, 90, "AH");
        ComparedSpot b = spot("布良", 2);
        spots.with(a, b);
        conditions.willReturn(a.location(), found(OPEN_METEO)).willReturn(b.location(), found(OPEN_METEO));
        CompareSpotsService service = service(display(10, 3));

        service.compare(service.resolveSelection(new SelectionInput("2026-12-24", null, null)));

        assertThat(conditions.calls())
                .containsExactlyInAnyOrder(
                        new FakeConditionsSource.Call(a.location(), "AH", TODAY, TODAY.plusDays(3)),
                        new FakeConditionsSource.Call(b.location(), null, TODAY, TODAY.plusDays(3)));
    }

    @Test
    void 同時に要求する釣り場数は上限を超えない() throws Exception {
        List<ComparedSpot> five =
                IntStream.rangeClosed(1, 5).mapToObj(i -> spot("釣り場" + i, i)).toList();
        spots.with(five.toArray(ComparedSpot[]::new));
        five.forEach(spot -> conditions.willReturn(spot.location(), found(OPEN_METEO)));
        conditions.holdCalls();
        CompareSpotsService service = service(display(10, 2));
        Selection selection = service.resolveSelection(new SelectionInput(null, null, null));
        AtomicReference<ComparisonTable> result = new AtomicReference<>();
        Thread caller = Thread.ofPlatform().start(() -> result.set(service.compare(selection)));

        // 上限の 2 件は止めた呼び出しに入る。3 件目は上限の許可を待つので入らない
        assertThat(conditions.awaitEntered(2, WAIT)).isTrue();
        assertThat(conditions.awaitEntered(1, Duration.ofMillis(300))).isFalse();
        assertThat(conditions.concurrentCalls()).isEqualTo(2);
        conditions.releaseCalls();
        caller.join(WAIT);

        assertThat(caller.isAlive()).isFalse();
        assertThat(result.get().rows())
                .extracting(SpotRow::spotName)
                .containsExactly("釣り場1", "釣り場2", "釣り場3", "釣り場4", "釣り場5");
        assertThat(conditions.callCount()).isEqualTo(5);
        assertThat(conditions.maxConcurrentCalls()).isEqualTo(2);
    }

    @Test
    void 出典は比較できた行の順に集めて重複を除く() {
        ComparedSpot a = spot("相浜", 1);
        ComparedSpot b = spot("布良", 2);
        ComparedSpot c = spot("館山", 3);
        spots.with(a, b, c);
        conditions
                .willReturn(a.location(), found(OPEN_METEO, JMA))
                .willReturn(b.location(), found(new Attribution("気象庁", URI.create("https://www.jma.go.jp/"), null)))
                .willReturn(c.location(), found(NOAA, OPEN_METEO));
        CompareSpotsService service = service(display(10, 3));

        ComparisonTable table = service.compare(service.resolveSelection(new SelectionInput(null, null, null)));

        assertThat(table.attributions()).containsExactly(OPEN_METEO, JMA, NOAA);
    }

    @Test
    void 待っている間に割り込まれたら割り込みの状態を戻して想定外の失敗にする() throws Exception {
        ComparedSpot a = spot("相浜", 1);
        spots.with(a);
        conditions.willReturn(a.location(), found(OPEN_METEO)).holdCalls();
        CompareSpotsService service = service(display(10, 3));
        Selection selection = service.resolveSelection(new SelectionInput(null, null, null));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        Thread caller = Thread.ofPlatform().start(() -> {
            try {
                service.compare(selection);
            } catch (RuntimeException e) {
                thrown.set(e);
                interruptedAfter.set(Thread.currentThread().isInterrupted());
            }
        });

        assertThat(conditions.awaitEntered(1, WAIT)).isTrue();
        caller.interrupt();
        caller.join(WAIT);

        assertThat(caller.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOf(IllegalStateException.class);
        assertThat(interruptedAfter).isTrue();
    }

    // ---- 前提を作る

    private CompareSpotsService service(DisplaySettings display) {
        return new CompareSpotsService(spots, conditions, parameters(), display, CLOCK);
    }

    private static DisplaySettings display(int maxSpots, int maxConcurrentRequests) {
        return new DisplaySettings(maxSpots, LocalTime.of(5, 0), LocalTime.of(19, 0), maxConcurrentRequests);
    }

    private static Coordinates location(int index) {
        return new Coordinates(34.9 + index * 0.01, 139.8);
    }

    private static ComparedSpot spot(String name, int index) {
        return new ComparedSpot(name, location(index), SpotType.BREAKWATER, 180, null);
    }

    /// 比較できる日付の 4 日の日別の値を持ち、時間別の値を持たない条件データ。
    private static ConditionsSource.ConditionsLookup found(Attribution... attributions) {
        SourceSnapshot ok = new SourceSnapshot(SourceState.OK, TODAY.atStartOfDay(TOKYO), false, null);
        List<DailyValues> daily = IntStream.range(0, 4)
                .mapToObj(i ->
                        new DailyValues(TODAY.plusDays(i), List.of(), List.of(), false, null, null, TidePhase.OOSHIO))
                .toList();
        return new ConditionsSource.ConditionsLookup.Found(new ConditionsSnapshot(
                List.of(), daily, ok, ok, ok, 1.0, false, null, null, Arrays.asList(attributions)));
    }

    private static ScoringParameters parameters() {
        Map<SpotType, Double> weights =
                Arrays.stream(SpotType.values()).collect(Collectors.toMap(type -> type, type -> 1.0));
        Map<SpotType, ThresholdScale> waves = Arrays.stream(SpotType.values())
                .collect(Collectors.toMap(type -> type, type -> new ThresholdScale(List.of(), 0)));
        return new ScoringParameters(
                50,
                new ThresholdScale(List.of(), 0),
                new WindDirectionScoring(45, 45, -5, 5, 2.0, weights),
                waves,
                new ThresholdScale(List.of(), 0),
                Duration.ofHours(1),
                0,
                Arrays.stream(TidePhase.values()).collect(Collectors.toMap(phase -> phase, phase -> 0)),
                Duration.ofHours(1),
                0);
    }
}
