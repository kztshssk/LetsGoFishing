package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.Judgement;
import com.letsgofishing.comparison.ScoreBasis;
import com.letsgofishing.comparison.ScoringItem;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ReferenceScorer.ScoringInput;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/// 採点項目ごとの点数と判定を、合計に頼らず項目ごとに確かめる。しきい値、種別ごとの重みと丸め（0.5 は正の無限大の側）、
/// 風速の下限未満、遠方の予報地点の印、欠けた項目のデータなし（spot-comparison 要件 5.2〜5.10、7.1、8.2）。
class ReferenceScorerItemsTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final ZonedDateTime NOON = at(12, 0);
    private static final int SEAWARD_SOUTH = 180;

    private static final ScoringParameters PARAMETERS = new ScoringParameters(
            50,
            new ThresholdScale(List.of(new Threshold(3, 10), new Threshold(6, 0), new Threshold(9, -10)), -25),
            new WindDirectionScoring(
                    45, 45, -5, 5, 2.0, Map.of(SpotType.BREAKWATER, 1.0, SpotType.ROCKY, 0.5, SpotType.SURF, 1.5)),
            Map.of(
                    SpotType.BREAKWATER,
                    new ThresholdScale(List.of(new Threshold(0.5, 5), new Threshold(1.0, 0)), -10),
                    SpotType.ROCKY,
                    new ThresholdScale(List.of(new Threshold(1.0, 5)), -15),
                    SpotType.SURF,
                    new ThresholdScale(List.of(new Threshold(1.5, 0)), -20)),
            new ThresholdScale(List.of(new Threshold(0.1, 0), new Threshold(1.0, -5)), -15),
            Duration.ofHours(1),
            8,
            Map.of(
                    TidePhase.OOSHIO, 10,
                    TidePhase.NAKASHIO, 5,
                    TidePhase.KOSHIO, -5,
                    TidePhase.NAGASHIO, -10,
                    TidePhase.WAKASHIO, 0),
            Duration.ofHours(1),
            7);

    private final ReferenceScorer scorer = new ReferenceScorer(PARAMETERS);

    // 風速

    @ParameterizedTest
    @CsvSource({"0.0, 10", "2.9, 10", "3.0, 0", "8.9, -10", "9.0, -25", "15.0, -25"})
    void 風速はしきい値の段の点数にする(double windSpeedMs, int expected) {
        ScoreBasis basis = scorer.windSpeed(input().windSpeed(windSpeedMs).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.WIND_SPEED, expected, new Judgement.WindSpeed(windSpeedMs)));
    }

    @Test
    void 風速が欠けていれば風速は0点でデータなし() {
        ScoreBasis basis = scorer.windSpeed(input().windSpeed(null).build());

        assertThat(basis).isEqualTo(new ScoreBasis(ScoringItem.WIND_SPEED, 0, new Judgement.NoData()));
    }

    // 風向

    @ParameterizedTest
    @CsvSource({
        "BREAKWATER, 180.0, HEADWIND, -5",
        "BREAKWATER, 0.0, TAILWIND, 5",
        "BREAKWATER, 90.0, CROSSWIND, 0",
        "SURF, 180.0, HEADWIND, -7",
        "SURF, 0.0, TAILWIND, 8",
        "SURF, 270.0, CROSSWIND, 0"
    })
    void 風向は関係ごとの点数に種別の重みを掛ける(SpotType spotType, double windDirectionDeg, WindRelation relation, int expected) {
        ScoreBasis basis = scorer.windDirection(input().spotType(spotType)
                .windSpeed(5.0)
                .windDirection(windDirectionDeg)
                .build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.WIND_DIRECTION,
                        expected,
                        new Judgement.WindDirection(relation, 5.0, spotType, false)));
    }

    @Test
    void 重みを掛けた点数の0点5は正の無限大の側に丸める() {
        // 磯の重み 0.5: 向かい風 -5 × 0.5 = -2.5 → -2、追い風 5 × 0.5 = 2.5 → 3（Math.round）
        ScoreBasis headwind = scorer.windDirection(input().spotType(SpotType.ROCKY)
                .windSpeed(5.0)
                .windDirection(180.0)
                .build());
        ScoreBasis tailwind = scorer.windDirection(input().spotType(SpotType.ROCKY)
                .windSpeed(5.0)
                .windDirection(0.0)
                .build());

        assertThat(headwind.points()).isEqualTo(-2);
        assertThat(tailwind.points()).isEqualTo(3);
    }

    @Test
    void 風速が下限未満なら風向は0点で下限未満の印を付ける() {
        ScoreBasis basis =
                scorer.windDirection(input().windSpeed(1.9).windDirection(180.0).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.WIND_DIRECTION,
                        0,
                        new Judgement.WindDirection(WindRelation.HEADWIND, 1.9, SpotType.BREAKWATER, true)));
    }

    @Test
    void 風速がちょうど下限なら風向を採点する() {
        ScoreBasis basis =
                scorer.windDirection(input().windSpeed(2.0).windDirection(180.0).build());

        assertThat(basis.points()).isEqualTo(-5);
        assertThat(basis.judgement())
                .isEqualTo(new Judgement.WindDirection(WindRelation.HEADWIND, 2.0, SpotType.BREAKWATER, false));
    }

    @Test
    void 風速か風向が欠けていれば風向は0点でデータなし() {
        ScoreBasis noSpeed = scorer.windDirection(
                input().windSpeed(null).windDirection(180.0).build());
        ScoreBasis noDirection =
                scorer.windDirection(input().windSpeed(5.0).windDirection(null).build());

        ScoreBasis noData = new ScoreBasis(ScoringItem.WIND_DIRECTION, 0, new Judgement.NoData());
        assertThat(noSpeed).isEqualTo(noData);
        assertThat(noDirection).isEqualTo(noData);
    }

    // 有義波高

    @ParameterizedTest
    @CsvSource({
        "BREAKWATER, 0.4, 5",
        "BREAKWATER, 0.5, 0",
        "BREAKWATER, 1.0, -10",
        "ROCKY, 0.9, 5",
        "ROCKY, 1.0, -15",
        "SURF, 1.4, 0",
        "SURF, 1.5, -20"
    })
    void 有義波高は種別ごとのしきい値で採点する(SpotType spotType, double waveHeightM, int expected) {
        ScoreBasis basis = scorer.waveHeight(
                input().spotType(spotType).waveHeight(waveHeightM).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.WAVE_HEIGHT, expected, new Judgement.WaveHeight(waveHeightM, spotType, false)));
    }

    @Test
    void 遠方の予報地点なら有義波高の判定に印を付ける() {
        ScoreBasis basis =
                scorer.waveHeight(input().waveHeight(0.4).farForecastPoint(true).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.WAVE_HEIGHT, 5, new Judgement.WaveHeight(0.4, SpotType.BREAKWATER, true)));
    }

    @Test
    void 有義波高が欠けていれば0点でデータなし() {
        ScoreBasis basis = scorer.waveHeight(
                input().waveHeight(null).farForecastPoint(true).build());

        assertThat(basis).isEqualTo(new ScoreBasis(ScoringItem.WAVE_HEIGHT, 0, new Judgement.NoData()));
    }

    // 降水量

    @ParameterizedTest
    @CsvSource({"0.0, 0", "0.1, -5", "0.9, -5", "1.0, -15"})
    void 降水量はしきい値の段の点数にする(double precipitationMm, int expected) {
        ScoreBasis basis =
                scorer.precipitation(input().precipitation(precipitationMm).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.PRECIPITATION, expected, new Judgement.Precipitation(precipitationMm)));
    }

    @Test
    void 降水量が欠けていれば0点でデータなし() {
        ScoreBasis basis = scorer.precipitation(input().precipitation(null).build());

        assertThat(basis).isEqualTo(new ScoreBasis(ScoringItem.PRECIPITATION, 0, new Judgement.NoData()));
    }

    // 潮が動く時間帯

    @Test
    void 満潮の前後の時間内なら潮が動く時間帯の点数にする() {
        TideEvent high = new TideEvent(at(12, 40), 180);
        TideEvent low = new TideEvent(at(18, 50), 20);

        ScoreBasis basis = scorer.movingTide(
                input().highs(List.of(high)).lows(List.of(low)).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MOVING_TIDE, 8, new Judgement.MovingTide(high, true, false)));
    }

    @Test
    void 干潮の前後の時間ちょうどは内側に含み推定の印を写す() {
        TideEvent high = new TideEvent(at(6, 30), 180);
        TideEvent low = new TideEvent(at(11, 0), 20);

        ScoreBasis basis = scorer.movingTide(input().highs(List.of(high))
                .lows(List.of(low))
                .tideEventsEstimated(true)
                .build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MOVING_TIDE, 8, new Judgement.MovingTide(low, false, true)));
    }

    @Test
    void 満干の両方が前後の時間内なら近いほうを判定に使う() {
        TideEvent high = new TideEvent(at(11, 10), 180);
        TideEvent low = new TideEvent(at(12, 30), 20);

        ScoreBasis basis = scorer.movingTide(
                input().highs(List.of(high)).lows(List.of(low)).build());

        assertThat(basis.points()).isEqualTo(8);
        assertThat(basis.judgement()).isEqualTo(new Judgement.MovingTide(low, false, false));
    }

    @Test
    void 前後の時間内に満干がなければ潮が動く時間帯は0点() {
        TideEvent high = new TideEvent(at(6, 0), 180);
        TideEvent low = new TideEvent(at(13, 1), 20);

        ScoreBasis basis = scorer.movingTide(
                input().highs(List.of(high)).lows(List.of(low)).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MOVING_TIDE, 0, new Judgement.MovingTide(null, false, false)));
    }

    @Test
    void 満干が1回もなければ潮が動く時間帯は0点でデータなし() {
        ScoreBasis basis =
                scorer.movingTide(input().highs(List.of()).lows(List.of()).build());

        assertThat(basis).isEqualTo(new ScoreBasis(ScoringItem.MOVING_TIDE, 0, new Judgement.NoData()));
    }

    // 潮回り

    @ParameterizedTest
    @EnumSource(TidePhase.class)
    void 潮回りは潮回りごとの点数にする(TidePhase tidePhase) {
        ScoreBasis basis = scorer.tidePhase(input().tidePhase(tidePhase).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(
                        ScoringItem.TIDE_PHASE,
                        PARAMETERS.tidePhasePoints().get(tidePhase),
                        new Judgement.TidePhaseOfDay(tidePhase)));
    }

    // まずめ

    @Test
    void 日の出の前後の時間内なら朝まずめの点数にする() {
        ZonedDateTime sunrise = at(6, 40);
        ZonedDateTime sunset = at(16, 30);

        ScoreBasis basis =
                scorer.mazume(input().time(at(6, 0)).sun(sunrise, sunset).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MAZUME, 7, new Judgement.Mazume(sunrise, sunset, true, false)));
    }

    @Test
    void 日の入りの前後の時間ちょうどは内側に含み夕まずめの点数にする() {
        ZonedDateTime sunrise = at(6, 40);
        ZonedDateTime sunset = at(16, 30);

        ScoreBasis basis =
                scorer.mazume(input().time(at(17, 30)).sun(sunrise, sunset).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MAZUME, 7, new Judgement.Mazume(sunrise, sunset, false, true)));
    }

    @Test
    void 朝まずめと夕まずめの両方に当たっても加点は1回() {
        ZonedDateTime sunrise = at(11, 30);
        ZonedDateTime sunset = at(12, 30);

        ScoreBasis basis = scorer.mazume(input().time(NOON).sun(sunrise, sunset).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MAZUME, 7, new Judgement.Mazume(sunrise, sunset, true, true)));
    }

    @Test
    void どちらの前後の時間にも当たらなければまずめは0点() {
        ZonedDateTime sunrise = at(6, 40);
        ZonedDateTime sunset = at(16, 30);

        ScoreBasis basis = scorer.mazume(input().time(NOON).sun(sunrise, sunset).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MAZUME, 0, new Judgement.Mazume(sunrise, sunset, false, false)));
    }

    @Test
    void どちらにも当たらず日の出か日の入りが欠けていればまずめは0点でデータなし() {
        ScoreBasis noSunrise =
                scorer.mazume(input().time(NOON).sun(null, at(16, 30)).build());
        ScoreBasis noSunset =
                scorer.mazume(input().time(NOON).sun(at(6, 40), null).build());

        ScoreBasis noData = new ScoreBasis(ScoringItem.MAZUME, 0, new Judgement.NoData());
        assertThat(noSunrise).isEqualTo(noData);
        assertThat(noSunset).isEqualTo(noData);
    }

    @Test
    void 日の入りが欠けていても朝まずめに当たれば点数にする() {
        ZonedDateTime sunrise = at(6, 40);

        ScoreBasis basis =
                scorer.mazume(input().time(at(6, 0)).sun(sunrise, null).build());

        assertThat(basis)
                .isEqualTo(new ScoreBasis(ScoringItem.MAZUME, 7, new Judgement.Mazume(sunrise, null, true, false)));
    }

    private static ZonedDateTime at(int hour, int minute) {
        return ZonedDateTime.of(2026, 12, 22, hour, minute, 0, 0, TOKYO);
    }

    private static InputBuilder input() {
        return new InputBuilder();
    }

    /// 採点の入力を、確かめる項目の値だけ変えて作る。既定は堤防・南向き・正午で、すべての値がある。
    private static final class InputBuilder {
        private ZonedDateTime time = NOON;
        private @Nullable Double windSpeedMs = 4.0;
        private @Nullable Double windDirectionDeg = 90.0;
        private @Nullable Double precipitationMm = 0.0;
        private @Nullable Double waveHeightM = 0.6;
        private SpotType spotType = SpotType.BREAKWATER;
        private boolean farForecastPoint;
        private List<TideEvent> highs = List.of(new TideEvent(at(6, 0), 180));
        private List<TideEvent> lows = List.of(new TideEvent(at(18, 0), 20));
        private boolean tideEventsEstimated;
        private @Nullable ZonedDateTime sunrise = at(6, 40);
        private @Nullable ZonedDateTime sunset = at(16, 30);
        private TidePhase tidePhase = TidePhase.NAKASHIO;

        InputBuilder time(ZonedDateTime value) {
            time = value;
            return this;
        }

        InputBuilder windSpeed(@Nullable Double value) {
            windSpeedMs = value;
            return this;
        }

        InputBuilder windDirection(@Nullable Double value) {
            windDirectionDeg = value;
            return this;
        }

        InputBuilder precipitation(@Nullable Double value) {
            precipitationMm = value;
            return this;
        }

        InputBuilder waveHeight(@Nullable Double value) {
            waveHeightM = value;
            return this;
        }

        InputBuilder spotType(SpotType value) {
            spotType = value;
            return this;
        }

        InputBuilder farForecastPoint(boolean value) {
            farForecastPoint = value;
            return this;
        }

        InputBuilder highs(List<TideEvent> value) {
            highs = value;
            return this;
        }

        InputBuilder lows(List<TideEvent> value) {
            lows = value;
            return this;
        }

        InputBuilder tideEventsEstimated(boolean value) {
            tideEventsEstimated = value;
            return this;
        }

        InputBuilder sun(@Nullable ZonedDateTime sunriseValue, @Nullable ZonedDateTime sunsetValue) {
            sunrise = sunriseValue;
            sunset = sunsetValue;
            return this;
        }

        InputBuilder tidePhase(TidePhase value) {
            tidePhase = value;
            return this;
        }

        ScoringInput build() {
            HourlyValues values = new HourlyValues(
                    time,
                    windSpeedMs,
                    windDirectionDeg,
                    null,
                    precipitationMm,
                    null,
                    waveHeightM,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
            return new ScoringInput(
                    values,
                    spotType,
                    SEAWARD_SOUTH,
                    farForecastPoint,
                    highs,
                    lows,
                    tideEventsEstimated,
                    sunrise,
                    sunset,
                    tidePhase);
        }
    }
}
