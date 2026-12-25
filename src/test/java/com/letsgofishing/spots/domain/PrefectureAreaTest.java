package com.letsgofishing.spots.domain;

import static com.letsgofishing.spots.domain.GeoPolygonTest.square;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 都道府県の区域の含む判定と範囲を確かめる（spot-registry 要件 9.3）。
class PrefectureAreaTest {

    private static GeoPolygon squarePolygon(double west, double south, double east, double north) {
        return new GeoPolygon(List.of(square(west, south, east, north)));
    }

    private final PrefectureArea islands = new PrefectureArea(
            "47",
            "沖縄県",
            "宮古・八重山諸島",
            List.of(squarePolygon(123.7, 24.2, 124.3, 24.5), squarePolygon(125.1, 24.7, 125.5, 24.9)));

    @Test
    void どれかの多角形が含めば含む() {
        assertThat(islands.contains(new Coordinates(24.35, 124.0))).isTrue();
        assertThat(islands.contains(new Coordinates(24.8, 125.3))).isTrue();
    }

    @Test
    void どの多角形も含まなければ含まない() {
        assertThat(islands.contains(new Coordinates(24.6, 124.7))).isFalse();
    }

    @Test
    void 範囲はすべての多角形を収める() {
        assertThat(islands.extent()).isEqualTo(new MapExtent(24.2, 123.7, 24.9, 125.5));
    }

    @Test
    void 分けていない区域は区域の名前を持たない() {
        PrefectureArea area = new PrefectureArea("13", "東京都", null, List.of(squarePolygon(139, 35.5, 139.9, 35.9)));

        assertThat(area.areaName()).isNull();
        assertThat(area.prefectureCode()).isEqualTo("13");
        assertThat(area.prefectureName()).isEqualTo("東京都");
        assertThat(area.polygons()).hasSize(1);
    }

    @Test
    void 多角形が0個の区域を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PrefectureArea("13", "東京都", null, List.of()));
    }

    @Test
    void 都道府県コードが2桁の数字でない区域を拒否する() {
        GeoPolygon polygon = squarePolygon(139, 35.5, 139.9, 35.9);

        assertThatIllegalArgumentException().isThrownBy(() -> new PrefectureArea("1", "北海道", null, List.of(polygon)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new PrefectureArea("JP-13", "東京都", null, List.of(polygon)));
    }

    @Test
    void 都道府県名が空の区域を拒否する() {
        GeoPolygon polygon = squarePolygon(139, 35.5, 139.9, 35.9);

        assertThatIllegalArgumentException().isThrownBy(() -> new PrefectureArea("13", " ", null, List.of(polygon)));
    }
}
