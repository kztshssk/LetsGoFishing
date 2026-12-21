package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.Cell;
import com.letsgofishing.comparison.CellConditions;
import com.letsgofishing.comparison.CompassPoint;
import com.letsgofishing.comparison.DataKind;
import com.letsgofishing.comparison.DaySummary;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.ReferenceScore;
import com.letsgofishing.comparison.RowNotice;
import com.letsgofishing.comparison.SpotRow;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TideMovement;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.DailyValues;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.comparison.domain.ReferenceScorer.ScoringInput;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.stream.Collectors;

/// 1 釣り場の行の組み立て。比較対象の写しと条件データの写しから、選んだ日付の行（日別の要約・セル・行の警告）を作る
/// （spot-comparison 要件 1.2、3.1、3.5、3.7、4.1、4.3、4.6、6.6、8.1、8.3、8.4、design「ComparisonAssembler」）。
///
/// 潮汐の取得状態が欠損なら、条件データに満干があっても使わない。基準面は null、満干は空、潮位の動きは判定しない
/// （spot-comparison 要件 4.6）。潮位の動きと潮が動く時間帯は、日付の境目の前後も決められるよう条件データの全日分の満干で判定する。
public final class ComparisonAssembler {

    private final ScoringParameters parameters;
    private final WindRelationRule windRelationRule;
    private final ReferenceScorer scorer;

    public ComparisonAssembler(ScoringParameters parameters, WindRelationRule windRelationRule) {
        this.parameters = Objects.requireNonNull(parameters, "parameters must not be null");
        this.windRelationRule = Objects.requireNonNull(windRelationRule, "windRelationRule must not be null");
        this.scorer = new ReferenceScorer(parameters);
    }

    /// 選んだ日付の 1 釣り場の行を組み立てる。
    ///
    /// - セルは `timeSlots` と同じ並び。時間別の値がない時刻は、時刻のほかの全項目を null にする（spot-comparison 要件 3.7）
    /// - 表示している時間帯のうち、算出できたスコアが最大のセルすべてを最も高い時間帯にする。算出できたセルがなければどれも
    ///   最も高い時間帯にしない（spot-comparison 要件 6.6）
    /// - 行の警告は、遠方の予報地点 → 欠けているデータ（気象・波）→ 潮汐データなし → 潮位の代替 → 古いデータ（気象・波・潮汐）の順
    ///
    /// @param date 選んだ日付（Asia/Tokyo）。`snapshot` の日別の値に含まれていなければならない
    /// @param timeSlots 列の時刻（Asia/Tokyo）。時刻の比較は時点で行う
    /// @throws IllegalArgumentException `snapshot` に選んだ日付の日別の値がない（条件データは要求した全日分を返すので起こらない）
    public SpotRow.Compared assemble(
            ComparedSpot spot, ConditionsSnapshot snapshot, LocalDate date, List<ZonedDateTime> timeSlots) {
        DailyValues day = snapshot.daily().stream()
                .filter(daily -> daily.date().equals(date))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("選んだ日付の日別の値がありません: " + date));
        boolean tideAvailable = snapshot.tide().state() != SourceState.MISSING;
        List<TideEvent> highs = tideAvailable ? allEvents(snapshot, DailyValues::highTides) : List.of();
        List<TideEvent> lows = tideAvailable ? allEvents(snapshot, DailyValues::lowTides) : List.of();
        Map<Instant, HourlyValues> hourly = snapshot.hourly().stream()
                .collect(Collectors.toMap(values -> values.time().toInstant(), Function.identity(), (a, b) -> a));

        List<CellParts> parts = timeSlots.stream()
                .map(time -> cellParts(
                        spot,
                        snapshot,
                        day,
                        tideAvailable,
                        highs,
                        lows,
                        time,
                        hourly.getOrDefault(time.toInstant(), emptyValues(time))))
                .toList();
        OptionalInt bestScore = parts.stream()
                .map(CellParts::score)
                .filter(ReferenceScore.Scored.class::isInstance)
                .mapToInt(score -> ((ReferenceScore.Scored) score).score())
                .max();
        List<Cell> cells = parts.stream()
                .map(part -> new Cell(part.time(), part.conditions(), part.score(), isBest(part.score(), bestScore)))
                .toList();

        return new SpotRow.Compared(
                spot.name(), spot.type(), daySummary(snapshot, day, tideAvailable), cells, notices(snapshot));
    }

    private CellParts cellParts(
            ComparedSpot spot,
            ConditionsSnapshot snapshot,
            DailyValues day,
            boolean tideAvailable,
            List<TideEvent> highs,
            List<TideEvent> lows,
            ZonedDateTime time,
            HourlyValues values) {
        Double windDirectionDeg = values.windDirectionDeg();
        CompassPoint compassPoint = windDirectionDeg == null ? null : CompassPoint.fromDegrees(windDirectionDeg);
        WindRelation relation =
                windDirectionDeg == null ? null : windRelationRule.judge(windDirectionDeg, spot.seawardBearingDeg());
        TideMovement movement = TideMovementRule.movement(time, highs, lows, parameters.tideEventWindow());
        ReferenceScore score = scorer.score(new ScoringInput(
                values,
                spot.type(),
                spot.seawardBearingDeg(),
                farForecastPoint(snapshot),
                highs,
                lows,
                tideAvailable && day.tideEventsEstimated(),
                day.sunrise(),
                day.sunset(),
                day.tidePhase()));
        return new CellParts(time, new CellConditions(values, compassPoint, relation, movement), score);
    }

    private static boolean isBest(ReferenceScore score, OptionalInt bestScore) {
        return score instanceof ReferenceScore.Scored scored
                && bestScore.isPresent()
                && scored.score() == bestScore.getAsInt();
    }

    private static DaySummary daySummary(ConditionsSnapshot snapshot, DailyValues day, boolean tideAvailable) {
        return new DaySummary(
                day.sunrise(),
                day.sunset(),
                day.tidePhase(),
                tideAvailable ? snapshot.tideDatum() : null,
                tideAvailable ? day.highTides() : List.of(),
                tideAvailable ? day.lowTides() : List.of(),
                tideAvailable && day.tideEventsEstimated());
    }

    /// 行の警告を design「ComparisonAssembler」の条件と順で作る。古いデータは取得時刻がなければ出さない（古いデータは必ず取得時刻を持つ）。
    private static List<RowNotice> notices(ConditionsSnapshot snapshot) {
        List<RowNotice> notices = new ArrayList<>();
        Double distanceKm = snapshot.waveForecastPointDistanceKm();
        if (farForecastPoint(snapshot) && distanceKm != null) {
            notices.add(new RowNotice.FarForecastPoint(distanceKm));
        }
        if (snapshot.weather().state() == SourceState.MISSING) {
            notices.add(new RowNotice.MissingData(DataKind.WEATHER));
        }
        if (snapshot.waves().state() == SourceState.MISSING) {
            notices.add(new RowNotice.MissingData(DataKind.WAVES));
        }
        if (snapshot.tide().state() == SourceState.MISSING) {
            notices.add(new RowNotice.NoTideData());
        }
        if (snapshot.tide().state() == SourceState.FALLBACK) {
            notices.add(new RowNotice.TideFallback(snapshot.tideFallbackReason()));
        }
        addStale(notices, DataKind.WEATHER, snapshot.weather());
        addStale(notices, DataKind.WAVES, snapshot.waves());
        addStale(notices, DataKind.TIDE, snapshot.tide());
        return notices;
    }

    private static void addStale(List<RowNotice> notices, DataKind kind, SourceSnapshot source) {
        ZonedDateTime fetchedAt = source.fetchedAt();
        if (source.stale() && fetchedAt != null) {
            notices.add(new RowNotice.StaleData(kind, fetchedAt));
        }
    }

    /// 波の予報地点が遠方警告の対象か。波が欠損なら波の値を出さないので対象にしない（spot-comparison 要件 8.1）。
    private static boolean farForecastPoint(ConditionsSnapshot snapshot) {
        return snapshot.waves().state() != SourceState.MISSING && snapshot.farFromLocation();
    }

    private static List<TideEvent> allEvents(
            ConditionsSnapshot snapshot, Function<DailyValues, List<TideEvent>> events) {
        return snapshot.daily().stream()
                .flatMap(day -> events.apply(day).stream())
                .toList();
    }

    private static HourlyValues emptyValues(ZonedDateTime time) {
        return new HourlyValues(time, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /// 最も高い時間帯を決める前のセルの中身。
    private record CellParts(ZonedDateTime time, CellConditions conditions, ReferenceScore score) {}
}
