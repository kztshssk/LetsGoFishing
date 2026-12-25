package com.letsgofishing.spots.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 方位の並びが 1〜4 つ・同じ値なし・値の小さい順を守ることを確かめる（spot-registry 要件 2.11〜2.14、3.6、3.16）。
class SeawardBearingsTest {

    @Test
    void 方位を値の小さい順に並べる() {
        assertThat(SeawardBearings.ofDegrees(List.of(270, 90)).degrees()).containsExactly(90, 270);
    }

    @Test
    void 方位が0個なら拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> SeawardBearings.ofDegrees(List.of()));
    }

    @Test
    void 方位が5つなら拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> SeawardBearings.ofDegrees(List.of(0, 90, 180, 270, 300)));
    }

    @Test
    void 方位が1つなら受け付ける() {
        assertThat(SeawardBearings.ofDegrees(List.of(180)).degrees()).containsExactly(180);
    }

    @Test
    void 方位が4つなら受け付ける() {
        assertThat(SeawardBearings.ofDegrees(List.of(359, 0, 180, 90)).degrees())
                .containsExactly(0, 90, 180, 359);
    }

    @Test
    void 同じ値の方位を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> SeawardBearings.ofDegrees(List.of(90, 90)));
    }

    @Test
    void 近い値の方位は受け付ける() {
        assertThat(SeawardBearings.ofDegrees(List.of(95, 85)).degrees()).containsExactly(85, 95);
    }

    @Test
    void 範囲外の方位を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> SeawardBearings.ofDegrees(List.of(90, 360)));
    }

    @Test
    void 返すリストを変更できない() {
        SeawardBearings bearings = SeawardBearings.ofDegrees(List.of(270, 90));

        assertThatThrownBy(() -> bearings.degrees().add(0)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> bearings.values().add(new SeawardBearing(0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void 渡したリストを後で変えても並びは変わらない() {
        List<Integer> degrees = new ArrayList<>(List.of(270, 90));
        SeawardBearings bearings = SeawardBearings.ofDegrees(degrees);

        degrees.add(180);

        assertThat(bearings.degrees()).containsExactly(90, 270);
    }

    @Test
    void 構築子でも値の小さい順に並べ重複を拒否する() {
        assertThat(new SeawardBearings(List.of(new SeawardBearing(270), new SeawardBearing(90))).degrees())
                .containsExactly(90, 270);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new SeawardBearings(List.of(new SeawardBearing(90), new SeawardBearing(90))));
    }

    @Test
    void 最も小さい方位を返す() {
        assertThat(SeawardBearings.ofDegrees(List.of(270, 45, 180)).smallest()).isEqualTo(new SeawardBearing(45));
    }
}
