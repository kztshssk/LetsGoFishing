package com.letsgofishing.comparison;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/// 16 方位への変換の境目を確かめる（spot-comparison 要件 3.1、design「比較一覧の型」の `CompassPoint`）。
class CompassPointTest {

    @ParameterizedTest
    @CsvSource({
        "0, N",
        "11.249, N",
        "11.25, NNE",
        "22.5, NNE",
        "45, NE",
        "90, E",
        "180, S",
        "270, W",
        "326.249, NW",
        "326.25, NNW",
        "348.749, NNW",
        "348.75, N",
        "360, N",
    })
    void 方位を22と半度ずつの16に分け境目は時計回りの側にする(double degrees, CompassPoint expected) {
        assertThat(CompassPoint.fromDegrees(degrees)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"-11.25, N", "-11.26, NNW", "-0.0, N", "371.25, NNE", "720, N"})
    void 範囲の外の角度は360度で回した方位にする(double degrees, CompassPoint expected) {
        assertThat(CompassPoint.fromDegrees(degrees)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void 有限でない角度は例外にする(double degrees) {
        assertThatIllegalArgumentException().isThrownBy(() -> CompassPoint.fromDegrees(degrees));
    }
}
