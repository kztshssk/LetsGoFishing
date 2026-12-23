package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// しきい値の段の境目と不変条件を確かめる（spot-comparison design「ThresholdScale・ScoringParameters」）。
class ThresholdScaleTest {

    /// 風速の既定値と同じ段（3 未満 +15、5 未満 +5、7 未満 −5、10 未満 −20、以上 −35）。
    private static final ThresholdScale WIND_SPEED = new ThresholdScale(
            List.of(new Threshold(3, 15), new Threshold(5, 5), new Threshold(7, -5), new Threshold(10, -20)), -35);

    @Test
    void 値が最初に当たった段の点数を返す() {
        assertThat(WIND_SPEED.pointsFor(0)).isEqualTo(15);
        assertThat(WIND_SPEED.pointsFor(2.99)).isEqualTo(15);
        assertThat(WIND_SPEED.pointsFor(4.5)).isEqualTo(5);
        assertThat(WIND_SPEED.pointsFor(9.99)).isEqualTo(-20);
    }

    @Test
    void ちょうどbelowの値は次の段にする() {
        assertThat(WIND_SPEED.pointsFor(3)).isEqualTo(5);
        assertThat(WIND_SPEED.pointsFor(5)).isEqualTo(-5);
        assertThat(WIND_SPEED.pointsFor(7)).isEqualTo(-20);
    }

    @Test
    void どの段にも当たらなければ以上の点数を返す() {
        assertThat(WIND_SPEED.pointsFor(10)).isEqualTo(-35);
        assertThat(WIND_SPEED.pointsFor(25)).isEqualTo(-35);
    }

    @Test
    void しきい値が昇順でなければ例外にする() {
        List<Threshold> descending = List.of(new Threshold(5, 5), new Threshold(3, 15));

        assertThatThrownBy(() -> new ThresholdScale(descending, -35))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("昇順");
    }

    @Test
    void 同じしきい値が続けば昇順でないとして例外にする() {
        List<Threshold> duplicated = List.of(new Threshold(3, 15), new Threshold(3, 5));

        assertThatThrownBy(() -> new ThresholdScale(duplicated, -35))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("昇順");
    }

    @Test
    void しきい値が有限でなければ例外にする() {
        assertThatThrownBy(() -> new Threshold(Double.NaN, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Threshold(Double.POSITIVE_INFINITY, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 渡したリストを後から変えても段は変わらない() {
        List<Threshold> thresholds = new ArrayList<>(List.of(new Threshold(3, 15)));
        ThresholdScale scale = new ThresholdScale(thresholds, -35);

        thresholds.add(new Threshold(5, 5));

        assertThat(scale.thresholds()).hasSize(1);
        assertThat(scale.pointsFor(4)).isEqualTo(-35);
    }
}
