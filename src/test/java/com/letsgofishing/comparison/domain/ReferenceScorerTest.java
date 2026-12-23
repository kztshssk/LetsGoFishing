package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.Judgement;
import com.letsgofishing.comparison.ReferenceScore;
import com.letsgofishing.comparison.ScoreBasis;
import com.letsgofishing.comparison.ScoringItem;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.domain.ReferenceScorer.ScoringInput;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/// 採点の入口を確かめる。基準点と 7 項目の合計、0〜100 に収めたことの印、欠けの印、算出不可、根拠の順、同じ入力から同じ結果
/// （spot-comparison 要件 5.1、5.11、6.4、7.2、7.3）。
class ReferenceScorerTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");

    @Test
    void 基準点と7項目の点数を合計してスコアにする() {
        // 既定の入力は潮回り（中潮）の +5 だけで、ほかの項目は 0 点
        ReferenceScore score = scorer(50).score(input().build());

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.score()).isEqualTo(55);
            assertThat(scored.baseScore()).isEqualTo(50);
            assertThat(scored.unclampedTotal()).isEqualTo(55);
            assertThat(scored.clamped()).isFalse();
            assertThat(scored.partial()).isFalse();
            assertThat(scored.unclampedTotal())
                    .isEqualTo(scored.baseScore()
                            + scored.bases().stream()
                                    .mapToInt(ScoreBasis::points)
                                    .sum());
        });
    }

    @Test
    void 合計がちょうど100なら範囲に収めた印を立てない() {
        ReferenceScore score = scorer(95).score(input().build());

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.score()).isEqualTo(100);
            assertThat(scored.unclampedTotal()).isEqualTo(100);
            assertThat(scored.clamped()).isFalse();
        });
    }

    @Test
    void 合計が100を超えれば100に収めて印を立てる() {
        // 90 + 風速 10 + 追い風 5 + 波高 5 + 降水 0 + 潮が動く 8 + 大潮 10 + まずめ 7 = 135
        ScoringInput input = input().time(at(6, 0))
                .windSpeed(2.0)
                .windDirection(0.0)
                .waveHeight(0.4)
                .tidePhase(TidePhase.OOSHIO)
                .build();

        ReferenceScore score = scorer(90).score(input);

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.score()).isEqualTo(100);
            assertThat(scored.unclampedTotal()).isEqualTo(135);
            assertThat(scored.clamped()).isTrue();
            assertThat(scored.unclampedTotal())
                    .isEqualTo(scored.baseScore()
                            + scored.bases().stream()
                                    .mapToInt(ScoreBasis::points)
                                    .sum());
        });
    }

    @Test
    void 合計が0未満なら0に収めて印を立てる() {
        // 10 + 風速 -25 + 向かい風 -5 + 波高 -10 + 降水 -15 + 潮が動く 0 + 長潮 -10 + まずめ 0 = -55
        ScoringInput input = input().windSpeed(10.0)
                .windDirection(180.0)
                .waveHeight(1.2)
                .precipitation(2.0)
                .tidePhase(TidePhase.NAGASHIO)
                .build();

        ReferenceScore score = scorer(10).score(input);

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.score()).isZero();
            assertThat(scored.unclampedTotal()).isEqualTo(-55);
            assertThat(scored.clamped()).isTrue();
        });
    }

    @Test
    void 合計がちょうど0なら範囲に収めた印を立てない() {
        ReferenceScore score = scorer(-5).score(input().build());

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.score()).isZero();
            assertThat(scored.unclampedTotal()).isZero();
            assertThat(scored.clamped()).isFalse();
        });
    }

    @Test
    void 一つでもデータなしの項目があれば欠けの印を立てる() {
        ReferenceScore score = scorer(50).score(input().windDirection(null).build());

        assertThat(score).isInstanceOfSatisfying(ReferenceScore.Scored.class, scored -> {
            assertThat(scored.partial()).isTrue();
            assertThat(scored.bases())
                    .filteredOn(basis -> basis.judgement() instanceof Judgement.NoData)
                    .extracting(ScoreBasis::item)
                    .containsExactly(ScoringItem.WIND_DIRECTION);
        });
    }

    @Test
    void 風速と有義波高と降水量のうち二つが欠けても算出して欠けの印を立てる() {
        ReferenceScore score = scorer(50)
                .score(input().windSpeed(null)
                        .waveHeight(null)
                        .precipitation(0.0)
                        .build());

        assertThat(score)
                .isInstanceOfSatisfying(
                        ReferenceScore.Scored.class,
                        scored -> assertThat(scored.partial()).isTrue());
    }

    @Test
    void 風速と有義波高と降水量がすべて欠けていれば算出不可にする() {
        ReferenceScore score = scorer(50)
                .score(input().windSpeed(null)
                        .waveHeight(null)
                        .precipitation(null)
                        .windDirection(180.0)
                        .build());

        assertThat(score).isEqualTo(new ReferenceScore.NotScorable());
    }

    @Test
    void 根拠は7項目を採点項目の順に並べる() {
        ReferenceScore score = scorer(50).score(input().windSpeed(null).build());

        assertThat(score)
                .isInstanceOfSatisfying(
                        ReferenceScore.Scored.class,
                        scored -> assertThat(scored.bases())
                                .extracting(ScoreBasis::item)
                                .containsExactlyElementsOf(Arrays.asList(ScoringItem.values())));
    }

    @Test
    void 同じ入力を2回採点すると同じ結果になる() {
        ReferenceScorer scorer = scorer(50);
        ScoringInput input = input().time(at(6, 0)).windDirection(0.0).build();

        assertThat(scorer.score(input)).isEqualTo(scorer.score(input));
    }

    private static ReferenceScorer scorer(int baseScore) {
        return new ReferenceScorer(new ScoringParameters(
                baseScore,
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
                7));
    }

    private static ZonedDateTime at(int hour, int minute) {
        return ZonedDateTime.of(2026, 12, 21, hour, minute, 0, 0, TOKYO);
    }

    private static InputBuilder input() {
        return new InputBuilder();
    }

    /// 採点の入力を、確かめる値だけ変えて作る。既定は堤防・南向き・正午・中潮で、すべての値があり潮回りだけが加点になる。
    private static final class InputBuilder {
        private ZonedDateTime time = at(12, 0);
        private @Nullable Double windSpeedMs = 4.0;
        private @Nullable Double windDirectionDeg = 90.0;
        private @Nullable Double precipitationMm = 0.0;
        private @Nullable Double waveHeightM = 0.6;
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
                    SpotType.BREAKWATER,
                    180,
                    false,
                    List.of(new TideEvent(at(6, 0), 180)),
                    List.of(new TideEvent(at(18, 0), 20)),
                    false,
                    at(6, 40),
                    at(16, 30),
                    tidePhase);
        }
    }
}
