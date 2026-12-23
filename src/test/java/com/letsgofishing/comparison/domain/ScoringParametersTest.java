package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/// 採点パラメータの不変条件（種別・潮回りのキーがそろう）を確かめる（spot-comparison design「ThresholdScale・ScoringParameters」）。
class ScoringParametersTest {

    private static final ThresholdScale SCALE = new ThresholdScale(List.of(new Threshold(1, 5)), -5);

    @Test
    void 種別と潮回りのキーがそろっていれば作れる() {
        ScoringParameters parameters = parameters(waveHeights(), tidePhasePoints(), windDirection(weights()));

        assertThat(parameters.waveHeightM()).containsOnlyKeys(SpotType.values());
        assertThat(parameters.tidePhasePoints()).containsOnlyKeys(TidePhase.values());
        assertThat(parameters.windDirection().spotTypeWeights()).containsOnlyKeys(SpotType.values());
    }

    @Test
    void 有義波高のしきい値に欠けた種別があれば例外にする() {
        Map<SpotType, ThresholdScale> waveHeights = waveHeights();
        waveHeights.remove(SpotType.SURF);

        assertThatThrownBy(() -> parameters(waveHeights, tidePhasePoints(), windDirection(weights())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SURF");
    }

    @Test
    void 潮回りごとの点数に欠けた潮回りがあれば例外にする() {
        Map<TidePhase, Integer> tidePhasePoints = tidePhasePoints();
        tidePhasePoints.remove(TidePhase.WAKASHIO);

        assertThatThrownBy(() -> parameters(waveHeights(), tidePhasePoints, windDirection(weights())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("WAKASHIO");
    }

    @Test
    void 種別ごとの重みに欠けた種別があれば例外にする() {
        Map<SpotType, Double> weights = weights();
        weights.remove(SpotType.ROCKY);

        assertThatThrownBy(() -> windDirection(weights))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ROCKY");
    }

    @Test
    void 渡したマップを後から変えても採点パラメータは変わらない() {
        Map<SpotType, ThresholdScale> waveHeights = waveHeights();
        Map<TidePhase, Integer> tidePhasePoints = tidePhasePoints();
        Map<SpotType, Double> weights = weights();
        ScoringParameters parameters = parameters(waveHeights, tidePhasePoints, windDirection(weights));

        waveHeights.clear();
        tidePhasePoints.put(TidePhase.OOSHIO, 99);
        weights.clear();

        assertThat(parameters.waveHeightM()).containsOnlyKeys(SpotType.values());
        assertThat(parameters.tidePhasePoints()).containsEntry(TidePhase.OOSHIO, 10);
        assertThat(parameters.windDirection().spotTypeWeights()).containsOnlyKeys(SpotType.values());
    }

    private static ScoringParameters parameters(
            Map<SpotType, ThresholdScale> waveHeights,
            Map<TidePhase, Integer> tidePhasePoints,
            WindDirectionScoring windDirection) {
        return new ScoringParameters(
                50,
                SCALE,
                windDirection,
                waveHeights,
                SCALE,
                Duration.ofHours(1),
                10,
                tidePhasePoints,
                Duration.ofHours(1),
                10);
    }

    private static WindDirectionScoring windDirection(Map<SpotType, Double> weights) {
        return new WindDirectionScoring(45, 45, -10, 5, 3.0, weights);
    }

    private static Map<SpotType, ThresholdScale> waveHeights() {
        Map<SpotType, ThresholdScale> waveHeights = new EnumMap<>(SpotType.class);
        for (SpotType type : SpotType.values()) {
            waveHeights.put(type, SCALE);
        }
        return waveHeights;
    }

    private static Map<TidePhase, Integer> tidePhasePoints() {
        Map<TidePhase, Integer> points = new EnumMap<>(TidePhase.class);
        points.put(TidePhase.OOSHIO, 10);
        points.put(TidePhase.NAKASHIO, 5);
        points.put(TidePhase.KOSHIO, -5);
        points.put(TidePhase.NAGASHIO, -10);
        points.put(TidePhase.WAKASHIO, -5);
        return points;
    }

    private static Map<SpotType, Double> weights() {
        Map<SpotType, Double> weights = new EnumMap<>(SpotType.class);
        weights.put(SpotType.BREAKWATER, 1.0);
        weights.put(SpotType.ROCKY, 1.5);
        weights.put(SpotType.SURF, 1.5);
        return weights;
    }
}
