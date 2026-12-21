package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.Cell;
import com.letsgofishing.comparison.CompassPoint;
import com.letsgofishing.comparison.DataKind;
import com.letsgofishing.comparison.DaySummary;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.ReferenceScore;
import com.letsgofishing.comparison.RowNotice;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.SpotRow;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TideMovement;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.DailyValues;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import com.letsgofishing.core.Coordinates;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/// 1 釣り場の行の組み立てを確かめる。セルの条件、最も高い時間帯（同点はすべて、算出不可は除く）、日別の要約と基準面、行の警告の
/// 5 種類と順、時間別の値がない時刻（spot-comparison 要件 1.2、3.1、3.5、3.7、4.1、4.3、4.6、6.6、8.1、8.3、8.4）。
class ComparisonAssemblerTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private static final ZonedDateTime FETCHED_AT = ZonedDateTime.of(2026, 12, 21, 8, 0, 0, 0, TOKYO);
    private static final ComparedSpot SPOT =
            new ComparedSpot("布良", new Coordinates(34.92, 139.83), SpotType.ROCKY, 180, null);
    private static final SourceSnapshot OK = new SourceSnapshot(SourceState.OK, FETCHED_AT, false, null);
    private static final SourceSnapshot MISSING =
            new SourceSnapshot(SourceState.MISSING, null, false, SourceProblem.TIMEOUT);
    private static final SourceSnapshot STALE = new SourceSnapshot(SourceState.OK, FETCHED_AT, true, null);

    private final ComparisonAssembler assembler = assembler();

    @Test
    void 釣り場の名前と種別を行に写す() {
        SpotRow.Compared row = assembler.assemble(SPOT, snapshot().build(), DAY, List.of(at(DAY, 6)));

        assertThat(row.spotName()).isEqualTo("布良");
        assertThat(row.spotType()).isEqualTo(SpotType.ROCKY);
    }

    @Test
    void セルに時間別の値と16方位と風向の関係と潮位の動きを入れる() {
        HourlyValues values = hour(at(DAY, 6), 4.0, 180.0);
        ConditionsSnapshot snapshot = snapshot().hourly(values).build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of(at(DAY, 6)));

        Cell cell = row.cells().getFirst();
        assertThat(cell.time()).isEqualTo(at(DAY, 6));
        assertThat(cell.conditions().values()).isEqualTo(values);
        assertThat(cell.conditions().windCompassPoint()).isEqualTo(CompassPoint.S);
        // 海側 180° に対して風向 180° は向かい風
        assertThat(cell.conditions().windRelation()).isEqualTo(WindRelation.HEADWIND);
        // 次の満干は 9 時の満潮なので上げ
        assertThat(cell.conditions().tideMovement()).isEqualTo(TideMovement.RISING);
        assertThat(cell.score()).isInstanceOf(ReferenceScore.Scored.class);
    }

    @Test
    void 風向がなければ16方位と風向の関係は値なしにする() {
        ConditionsSnapshot snapshot =
                snapshot().hourly(hour(at(DAY, 6), 4.0, null)).build();

        Cell cell = assembler
                .assemble(SPOT, snapshot, DAY, List.of(at(DAY, 6)))
                .cells()
                .getFirst();

        assertThat(cell.conditions().windCompassPoint()).isNull();
        assertThat(cell.conditions().windRelation()).isNull();
    }

    @Test
    void 潮位の動きは日付の境目の前後の日の満干でも決める() {
        // 選んだ日付の 0 時は、前日 23 時 30 分の満潮の前後の時間（1 時間）の内側
        DailyValues previousDay = daily(
                DAY.minusDays(1),
                List.of(new TideEvent(DAY.minusDays(1).atTime(23, 30).atZone(TOKYO), 150.0)),
                List.of(),
                false);
        ConditionsSnapshot snapshot =
                snapshot().daily(previousDay, dailyOfDay()).build();

        Cell cell = assembler
                .assemble(SPOT, snapshot, DAY, List.of(at(DAY, 0)))
                .cells()
                .getFirst();

        assertThat(cell.conditions().tideMovement()).isEqualTo(TideMovement.NEAR_HIGH);
    }

    @Test
    void 時間別の値がない時刻は全項目を値なしにして算出不可にする() {
        ConditionsSnapshot snapshot =
                snapshot().hourly(hour(at(DAY, 6), 4.0, 180.0)).build();

        Cell cell = assembler
                .assemble(SPOT, snapshot, DAY, List.of(at(DAY, 7)))
                .cells()
                .getFirst();

        assertThat(cell.time()).isEqualTo(at(DAY, 7));
        assertThat(cell.conditions().values())
                .isEqualTo(new HourlyValues(
                        at(DAY, 7), null, null, null, null, null, null, null, null, null, null, null, null));
        assertThat(cell.conditions().windCompassPoint()).isNull();
        assertThat(cell.conditions().windRelation()).isNull();
        assertThat(cell.score()).isInstanceOf(ReferenceScore.NotScorable.class);
        assertThat(cell.best()).isFalse();
    }

    @Test
    void セルは列の時刻と同じ並びにする() {
        ConditionsSnapshot snapshot = snapshot()
                .hourly(hour(at(DAY, 9), 4.0, 90.0), hour(at(DAY, 6), 4.0, 90.0))
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of(at(DAY, 6), at(DAY, 9)));

        assertThat(row.cells()).extracting(Cell::time).containsExactly(at(DAY, 6), at(DAY, 9));
    }

    @Test
    void スコアが最大のセルすべてを最も高い時間帯にし算出不可は除く() {
        // 風速 2 m/s は +10、4 m/s は 0 点。8 時は値がなく算出不可
        ConditionsSnapshot snapshot = snapshot()
                .hourly(hour(at(DAY, 6), 2.0, 90.0), hour(at(DAY, 7), 4.0, 90.0), hour(at(DAY, 9), 2.0, 90.0))
                .build();

        SpotRow.Compared row =
                assembler.assemble(SPOT, snapshot, DAY, List.of(at(DAY, 6), at(DAY, 7), at(DAY, 8), at(DAY, 9)));

        assertThat(row.cells()).extracting(Cell::best).containsExactly(true, false, false, true);
    }

    @Test
    void 最も高い時間帯は表示している時間帯の中で決める() {
        // 12 時のほうが高いが、列にない時刻は比べない
        ConditionsSnapshot snapshot = snapshot()
                .hourly(hour(at(DAY, 6), 4.0, 90.0), hour(at(DAY, 12), 2.0, 90.0))
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of(at(DAY, 6)));

        assertThat(row.cells()).extracting(Cell::best).containsExactly(true);
    }

    @Test
    void 算出できたセルがなければ最も高い時間帯はない() {
        SpotRow.Compared row = assembler.assemble(SPOT, snapshot().build(), DAY, List.of(at(DAY, 6), at(DAY, 7)));

        assertThat(row.cells()).extracting(Cell::best).containsExactly(false, false);
        assertThat(row.cells()).extracting(Cell::score).allMatch(ReferenceScore.NotScorable.class::isInstance);
    }

    @Test
    void 日別の要約は選んだ日付の日の出と日の入りと潮回りと満干と基準面にする() {
        DailyValues day = dailyOfDay();
        DailyValues nextDay = daily(
                DAY.plusDays(1),
                List.of(new TideEvent(DAY.plusDays(1).atTime(10, 0).atZone(TOKYO), 140.0)),
                List.of(),
                false);
        ConditionsSnapshot snapshot = snapshot().daily(day, nextDay).build();

        DaySummary summary = assembler.assemble(SPOT, snapshot, DAY, List.of()).day();

        assertThat(summary)
                .isEqualTo(new DaySummary(
                        at(DAY, 6).plusMinutes(45),
                        at(DAY, 16).plusMinutes(35),
                        TidePhase.OOSHIO,
                        TideDatum.TIDE_TABLE_DATUM,
                        day.highTides(),
                        day.lowTides(),
                        false));
    }

    @Test
    void 代替の潮位から推定した満干は推定として日別の要約に入れる() {
        DailyValues day =
                daily(DAY, List.of(new TideEvent(at(DAY, 9), 80.0)), List.of(new TideEvent(at(DAY, 15), -60.0)), true);
        ConditionsSnapshot snapshot = snapshot()
                .daily(day)
                .tide(new SourceSnapshot(SourceState.FALLBACK, FETCHED_AT, false, SourceProblem.NO_STATION_NEARBY))
                .tideDatum(TideDatum.MEAN_SEA_LEVEL)
                .build();

        DaySummary summary = assembler.assemble(SPOT, snapshot, DAY, List.of()).day();

        assertThat(summary.tideDatum()).isEqualTo(TideDatum.MEAN_SEA_LEVEL);
        assertThat(summary.highTides()).isEqualTo(day.highTides());
        assertThat(summary.tideEventsEstimated()).isTrue();
    }

    @Test
    void 潮汐が欠損なら基準面はなく満干は空にする() {
        ConditionsSnapshot snapshot = snapshot().tide(MISSING).build();

        DaySummary summary = assembler.assemble(SPOT, snapshot, DAY, List.of()).day();

        assertThat(summary.tideDatum()).isNull();
        assertThat(summary.highTides()).isEmpty();
        assertThat(summary.lowTides()).isEmpty();
        assertThat(summary.tideEventsEstimated()).isFalse();
        assertThat(summary.tidePhase()).isEqualTo(TidePhase.OOSHIO);
    }

    @Test
    void すべての取得状態が正常なら行の警告はない() {
        SpotRow.Compared row = assembler.assemble(SPOT, snapshot().build(), DAY, List.of());

        assertThat(row.notices()).isEmpty();
    }

    @Test
    void 遠方の予報地点と欠けているデータと潮汐データなしと古いデータをこの順に並べる() {
        ConditionsSnapshot snapshot = snapshot()
                .weather(MISSING)
                .waves(STALE)
                .tide(MISSING)
                .farForecastPoint(32.5)
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of());

        assertThat(row.notices())
                .containsExactly(
                        new RowNotice.FarForecastPoint(32.5),
                        new RowNotice.MissingData(DataKind.WEATHER),
                        new RowNotice.NoTideData(),
                        new RowNotice.StaleData(DataKind.WAVES, FETCHED_AT));
    }

    @Test
    void 遠方の予報地点と潮位の代替と古いデータをこの順に並べ古いデータは気象と波と潮汐の順にする() {
        SourceSnapshot staleFallback =
                new SourceSnapshot(SourceState.FALLBACK, FETCHED_AT.plusHours(1), true, SourceProblem.NOT_PUBLISHED);
        ConditionsSnapshot snapshot = snapshot()
                .weather(STALE)
                .waves(STALE)
                .tide(staleFallback)
                .tideFallbackReason(SourceProblem.NOT_PUBLISHED)
                .tideDatum(TideDatum.MEAN_SEA_LEVEL)
                .farForecastPoint(40.0)
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of());

        assertThat(row.notices())
                .containsExactly(
                        new RowNotice.FarForecastPoint(40.0),
                        new RowNotice.TideFallback(SourceProblem.NOT_PUBLISHED),
                        new RowNotice.StaleData(DataKind.WEATHER, FETCHED_AT),
                        new RowNotice.StaleData(DataKind.WAVES, FETCHED_AT),
                        new RowNotice.StaleData(DataKind.TIDE, FETCHED_AT.plusHours(1)));
    }

    @Test
    void 欠けているデータは気象と波の順に並べ波が欠損なら遠方の予報地点は出さない() {
        ConditionsSnapshot snapshot = snapshot()
                .weather(MISSING)
                .waves(MISSING)
                .farForecastPoint(32.5)
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of());

        assertThat(row.notices())
                .containsExactly(
                        new RowNotice.MissingData(DataKind.WEATHER), new RowNotice.MissingData(DataKind.WAVES));
    }

    @Test
    void 潮位の代替の理由がなくても潮位の代替を出す() {
        ConditionsSnapshot snapshot = snapshot()
                .tide(new SourceSnapshot(SourceState.FALLBACK, FETCHED_AT, false, null))
                .build();

        SpotRow.Compared row = assembler.assemble(SPOT, snapshot, DAY, List.of());

        assertThat(row.notices()).containsExactly(new RowNotice.TideFallback(null));
    }

    private static ComparisonAssembler assembler() {
        ScoringParameters parameters = new ScoringParameters(
                50,
                new ThresholdScale(List.of(new Threshold(3, 10), new Threshold(6, 0)), -25),
                new WindDirectionScoring(
                        45, 45, -5, 5, 2.0, Map.of(SpotType.BREAKWATER, 1.0, SpotType.ROCKY, 1.0, SpotType.SURF, 1.0)),
                Map.of(
                        SpotType.BREAKWATER, new ThresholdScale(List.of(), 0),
                        SpotType.ROCKY, new ThresholdScale(List.of(), 0),
                        SpotType.SURF, new ThresholdScale(List.of(), 0)),
                new ThresholdScale(List.of(), 0),
                Duration.ofHours(1),
                0,
                Arrays.stream(TidePhase.values()).collect(Collectors.toMap(phase -> phase, phase -> 0)),
                Duration.ofHours(1),
                0);
        return new ComparisonAssembler(parameters, new WindRelationRule(parameters.windDirection()));
    }

    private static ZonedDateTime at(LocalDate date, int hour) {
        return date.atTime(hour, 0).atZone(TOKYO);
    }

    /// 風速・風向・降水量・有義波高がある時間別の値。風向の点数を 0 にしたいときは横風（90°）を渡す。
    private static HourlyValues hour(ZonedDateTime time, double windSpeedMs, @Nullable Double windDirectionDeg) {
        return new HourlyValues(
                time, windSpeedMs, windDirectionDeg, null, 0.0, 1, 0.5, null, null, null, null, null, 100.0);
    }

    /// 選んだ日付の日別の値。9 時に満潮、15 時に干潮、大潮。
    private static DailyValues dailyOfDay() {
        return daily(DAY, List.of(new TideEvent(at(DAY, 9), 150.0)), List.of(new TideEvent(at(DAY, 15), 20.0)), false);
    }

    private static DailyValues daily(LocalDate date, List<TideEvent> highs, List<TideEvent> lows, boolean estimated) {
        return new DailyValues(
                date,
                highs,
                lows,
                estimated,
                date.atTime(6, 45).atZone(TOKYO),
                date.atTime(16, 35).atZone(TOKYO),
                TidePhase.OOSHIO);
    }

    private static SnapshotBuilder snapshot() {
        return new SnapshotBuilder();
    }

    /// 条件データの写しを、確かめる値だけ変えて作る。既定は時間別の値なし、選んだ日付の日別の値、すべて正常、潮位表基準面。
    private static final class SnapshotBuilder {
        private List<HourlyValues> hourly = List.of();
        private List<DailyValues> daily = List.of(dailyOfDay());
        private SourceSnapshot weather = OK;
        private SourceSnapshot waves = OK;
        private SourceSnapshot tide = OK;
        private @Nullable Double distanceKm = 3.0;
        private boolean far = false;
        private @Nullable TideDatum tideDatum = TideDatum.TIDE_TABLE_DATUM;
        private @Nullable SourceProblem tideFallbackReason;

        SnapshotBuilder hourly(HourlyValues... values) {
            hourly = List.of(values);
            return this;
        }

        SnapshotBuilder daily(DailyValues... values) {
            daily = List.of(values);
            return this;
        }

        SnapshotBuilder weather(SourceSnapshot value) {
            weather = value;
            return this;
        }

        SnapshotBuilder waves(SourceSnapshot value) {
            waves = value;
            return this;
        }

        SnapshotBuilder tide(SourceSnapshot value) {
            tide = value;
            return this;
        }

        SnapshotBuilder farForecastPoint(double km) {
            distanceKm = km;
            far = true;
            return this;
        }

        SnapshotBuilder tideDatum(TideDatum value) {
            tideDatum = value;
            return this;
        }

        SnapshotBuilder tideFallbackReason(SourceProblem value) {
            tideFallbackReason = value;
            return this;
        }

        ConditionsSnapshot build() {
            return new ConditionsSnapshot(
                    hourly,
                    daily,
                    weather,
                    waves,
                    tide,
                    distanceKm,
                    far,
                    tideDatum,
                    tideFallbackReason,
                    new ArrayList<>());
        }
    }
}
