package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.Judgement;
import com.letsgofishing.comparison.ReferenceScore;
import com.letsgofishing.comparison.ScoreBasis;
import com.letsgofishing.comparison.ScoringItem;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/// 参考スコアの採点器。1 釣り場・1 時刻の条件から、参考スコアと採点項目ごとの加点・減点と判定を求める
/// （spot-comparison 要件 5.1〜5.11、6.4、7.1〜7.3、8.2、design「ReferenceScorer」）。
///
/// - 判定に必要な値が欠けた項目は 0 点・[Judgement.NoData]（spot-comparison 要件 7.1）
/// - 重みを掛けた点数は [Math#round(double)] で丸める（0.5 は正の無限大の側。-2.5 は -2、2.5 は 3）
/// - 時刻・乱数・採点パラメータ以外の状態を使わないので、同じ入力からは常に同じ結果になる（spot-comparison 要件 5.11）
public final class ReferenceScorer {

    private static final int MIN_SCORE = 0;
    private static final int MAX_SCORE = 100;

    private final ScoringParameters parameters;
    private final WindRelationRule windRelationRule;

    public ReferenceScorer(ScoringParameters parameters) {
        this.parameters = Objects.requireNonNull(parameters, "parameters must not be null");
        this.windRelationRule = new WindRelationRule(parameters.windDirection());
    }

    /// 採点の入力。1 釣り場・1 時刻の条件と、その釣り場とその日の値。
    ///
    /// @param values 時間別の値。時刻は採点する時刻
    /// @param spotType 釣り場の種別。風向の重みと有義波高のしきい値を選ぶ
    /// @param seawardBearingDeg 釣り場の海側の方位（度）。北を 0 とした時計回り
    /// @param farForecastPoint 波の予報地点が遠方警告の対象なら true（spot-comparison 要件 8.2）
    /// @param highs 満潮。条件データの全日分（日付の境目の前後の日を含む）。変更できない形で持つ
    /// @param lows 干潮。`highs` と同じ範囲。変更できない形で持つ
    /// @param tideEventsEstimated 満干を代替の潮位の極値から推定したなら true
    /// @param sunrise その日の日の出（Asia/Tokyo）。値がなければ null
    /// @param sunset その日の日の入り（Asia/Tokyo）。値がなければ null
    /// @param tidePhase その日の潮回り
    public record ScoringInput(
            HourlyValues values,
            SpotType spotType,
            int seawardBearingDeg,
            boolean farForecastPoint,
            List<TideEvent> highs,
            List<TideEvent> lows,
            boolean tideEventsEstimated,
            @Nullable ZonedDateTime sunrise,
            @Nullable ZonedDateTime sunset,
            TidePhase tidePhase) {

        public ScoringInput {
            Objects.requireNonNull(values, "values must not be null");
            Objects.requireNonNull(spotType, "spotType must not be null");
            Objects.requireNonNull(tidePhase, "tidePhase must not be null");
            highs = List.copyOf(highs);
            lows = List.copyOf(lows);
        }
    }

    /// 1 釣り場・1 時刻の参考スコアを求める（spot-comparison design「参考スコアの算出」）。
    ///
    /// - 風速・有義波高・降水量がすべて欠けていれば [ReferenceScore.NotScorable]（spot-comparison 要件 7.3）
    /// - それ以外は基準点と 7 項目の点数の合計を 0〜100 に収めてスコアにし、収める前の合計と収めたかどうかを返す
    ///   （spot-comparison 要件 5.1、6.4）。合計がちょうど 0 か 100 なら収めたことにしない
    /// - 1 つ以上の項目がデータなしなら欠けの印を立てる（spot-comparison 要件 7.2）
    /// - 根拠は常に 7 項目を [ScoringItem] の順に並べる（spot-comparison 要件 5.11）
    public ReferenceScore score(ScoringInput input) {
        HourlyValues values = input.values();
        if (values.windSpeedMs() == null && values.waveHeightM() == null && values.precipitationMm() == null) {
            return new ReferenceScore.NotScorable();
        }
        List<ScoreBasis> bases = List.of(
                windSpeed(input),
                windDirection(input),
                waveHeight(input),
                precipitation(input),
                movingTide(input),
                tidePhase(input),
                mazume(input));
        int unclampedTotal = parameters.baseScore()
                + bases.stream().mapToInt(ScoreBasis::points).sum();
        int score = Math.clamp(unclampedTotal, MIN_SCORE, MAX_SCORE);
        boolean partial = bases.stream().anyMatch(basis -> basis.judgement() instanceof Judgement.NoData);
        return new ReferenceScore.Scored(
                score, parameters.baseScore(), unclampedTotal, score != unclampedTotal, partial, bases);
    }

    /// 風速の項目。しきい値の段の点数にする（spot-comparison 要件 5.2）。風速が欠けていればデータなし。
    ScoreBasis windSpeed(ScoringInput input) {
        Double windSpeedMs = input.values().windSpeedMs();
        if (windSpeedMs == null) {
            return noData(ScoringItem.WIND_SPEED);
        }
        return new ScoreBasis(
                ScoringItem.WIND_SPEED,
                parameters.windSpeedMs().pointsFor(windSpeedMs),
                new Judgement.WindSpeed(windSpeedMs));
    }

    /// 風向の項目。向かい風・追い風の点数に種別ごとの重みを掛けて丸め、横風は 0 点にする（spot-comparison 要件 5.3、5.4）。
    ///
    /// 風速が下限未満なら関係にかかわらず 0 点で、判定に下限未満の印を付ける。ちょうど下限なら採点する（spot-comparison 要件 5.5）。
    /// 風速か風向が欠けていればデータなし。
    ScoreBasis windDirection(ScoringInput input) {
        Double windSpeedMs = input.values().windSpeedMs();
        Double windDirectionDeg = input.values().windDirectionDeg();
        if (windSpeedMs == null || windDirectionDeg == null) {
            return noData(ScoringItem.WIND_DIRECTION);
        }
        WindDirectionScoring scoring = parameters.windDirection();
        WindRelation relation = windRelationRule.judge(windDirectionDeg, input.seawardBearingDeg());
        boolean belowMinWindSpeed = windSpeedMs < scoring.minWindSpeedMs();
        int points = belowMinWindSpeed ? 0 : weightedPoints(relation, input.spotType(), scoring);
        return new ScoreBasis(
                ScoringItem.WIND_DIRECTION,
                points,
                new Judgement.WindDirection(relation, windSpeedMs, input.spotType(), belowMinWindSpeed));
    }

    /// 有義波高の項目。釣り場の種別ごとのしきい値の段の点数にし、遠方の予報地点なら判定に印を付ける
    /// （spot-comparison 要件 5.6、8.2）。有義波高が欠けていればデータなし。
    ScoreBasis waveHeight(ScoringInput input) {
        Double waveHeightM = input.values().waveHeightM();
        if (waveHeightM == null) {
            return noData(ScoringItem.WAVE_HEIGHT);
        }
        ThresholdScale scale = Objects.requireNonNull(parameters.waveHeightM().get(input.spotType()));
        return new ScoreBasis(
                ScoringItem.WAVE_HEIGHT,
                scale.pointsFor(waveHeightM),
                new Judgement.WaveHeight(waveHeightM, input.spotType(), input.farForecastPoint()));
    }

    /// 降水量の項目。しきい値の段の点数にする（spot-comparison 要件 5.7）。降水量が欠けていればデータなし。
    ScoreBasis precipitation(ScoringInput input) {
        Double precipitationMm = input.values().precipitationMm();
        if (precipitationMm == null) {
            return noData(ScoringItem.PRECIPITATION);
        }
        return new ScoreBasis(
                ScoringItem.PRECIPITATION,
                parameters.precipitationMm().pointsFor(precipitationMm),
                new Judgement.Precipitation(precipitationMm));
    }

    /// 潮が動く時間帯の項目。満潮・干潮の前後の時間内（境目ちょうどを含む）に満干があれば加点し、判定には最も近い満干を入れる
    /// （spot-comparison 要件 5.8）。同じ近さなら早いほう。満干が 1 回もなければデータなし。
    ScoreBasis movingTide(ScoringInput input) {
        if (input.highs().isEmpty() && input.lows().isEmpty()) {
            return noData(ScoringItem.MOVING_TIDE);
        }
        List<ZonedDateTime> eventTimes = Stream.concat(input.highs().stream(), input.lows().stream())
                .map(TideEvent::time)
                .toList();
        Optional<ZonedDateTime> nearestTime =
                TideMovementRule.nearest(input.values().time(), eventTimes, parameters.tideEventWindow());
        if (nearestTime.isEmpty()) {
            return new ScoreBasis(
                    ScoringItem.MOVING_TIDE, 0, new Judgement.MovingTide(null, false, input.tideEventsEstimated()));
        }
        Optional<TideEvent> nearestHigh = eventAt(input.highs(), nearestTime.get());
        TideEvent nearest = nearestHigh.orElseGet(
                () -> eventAt(input.lows(), nearestTime.get()).orElseThrow());
        return new ScoreBasis(
                ScoringItem.MOVING_TIDE,
                parameters.movingTidePoints(),
                new Judgement.MovingTide(nearest, nearestHigh.isPresent(), input.tideEventsEstimated()));
    }

    /// 潮回りの項目。潮回りごとの点数にする（spot-comparison 要件 5.9）。潮回りは常にあるのでデータなしにならない。
    ScoreBasis tidePhase(ScoringInput input) {
        int points = Objects.requireNonNull(parameters.tidePhasePoints().get(input.tidePhase()));
        return new ScoreBasis(ScoringItem.TIDE_PHASE, points, new Judgement.TidePhaseOfDay(input.tidePhase()));
    }

    /// まずめの項目。日の出・日の入りの前後の時間内（境目ちょうどを含む）なら加点する。両方に当たっても加点は 1 回
    /// （spot-comparison 要件 5.10）。
    ///
    /// どちらにも当たらず、日の出か日の入りが欠けていればデータなし（欠けたほうに当たっていたかもしれないため）。
    /// 片方が欠けていても、もう片方に当たれば加点する。
    ScoreBasis mazume(ScoringInput input) {
        ZonedDateTime sunrise = input.sunrise();
        ZonedDateTime sunset = input.sunset();
        boolean morning = isWithinSunEvent(input.values().time(), sunrise);
        boolean evening = isWithinSunEvent(input.values().time(), sunset);
        if (!morning && !evening && (sunrise == null || sunset == null)) {
            return noData(ScoringItem.MAZUME);
        }
        int points = morning || evening ? parameters.mazumePoints() : 0;
        return new ScoreBasis(ScoringItem.MAZUME, points, new Judgement.Mazume(sunrise, sunset, morning, evening));
    }

    private static int weightedPoints(WindRelation relation, SpotType spotType, WindDirectionScoring scoring) {
        int basePoints = switch (relation) {
            case HEADWIND -> scoring.headWindPoints();
            case TAILWIND -> scoring.tailWindPoints();
            case CROSSWIND -> 0;
        };
        double weight = Objects.requireNonNull(scoring.spotTypeWeights().get(spotType));
        return Math.toIntExact(Math.round(basePoints * weight));
    }

    private boolean isWithinSunEvent(ZonedDateTime t, @Nullable ZonedDateTime sunEvent) {
        if (sunEvent == null) {
            return false;
        }
        return TideMovementRule.nearest(t, List.of(sunEvent), parameters.sunEventWindow())
                .isPresent();
    }

    private static Optional<TideEvent> eventAt(List<TideEvent> events, ZonedDateTime time) {
        return events.stream().filter(event -> event.time().equals(time)).findFirst();
    }

    private static ScoreBasis noData(ScoringItem item) {
        return new ScoreBasis(item, 0, new Judgement.NoData());
    }
}
