package com.letsgofishing.spots.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 多角形の含む判定（外接矩形と偶奇則）と環の不変条件を確かめる（spot-registry 要件 9.3、9.6）。
class GeoPolygonTest {

    /// 経度・緯度の組を並べた点から閉じた環を作る（最初の点を最後に足す）。
    static List<Coordinates> ring(double... lonLat) {
        List<Coordinates> points = new ArrayList<>();
        for (int i = 0; i < lonLat.length; i += 2) {
            points.add(new Coordinates(lonLat[i + 1], lonLat[i]));
        }
        points.add(points.getFirst());
        return points;
    }

    /// 経度 west〜east、緯度 south〜north の四角形の環。
    static List<Coordinates> square(double west, double south, double east, double north) {
        return ring(west, south, east, south, east, north, west, north);
    }

    private static Coordinates at(double latitude, double longitude) {
        return new Coordinates(latitude, longitude);
    }

    @Test
    void 四角形の内の点を含む() {
        GeoPolygon polygon = new GeoPolygon(List.of(square(139, 35, 140, 36)));

        assertThat(polygon.contains(at(35.5, 139.5))).isTrue();
    }

    @Test
    void 四角形の外の点を含まない() {
        GeoPolygon polygon = new GeoPolygon(List.of(square(139, 35, 140, 36)));

        assertThat(polygon.contains(at(36.5, 139.5))).isFalse();
        assertThat(polygon.contains(at(35.5, 140.5))).isFalse();
    }

    @Test
    void 穴の中の点を含まず穴の外の点は含む() {
        GeoPolygon polygon = new GeoPolygon(List.of(square(139, 35, 140, 36), square(139.4, 35.4, 139.6, 35.6)));

        assertThat(polygon.contains(at(35.5, 139.5))).isFalse();
        assertThat(polygon.contains(at(35.2, 139.2))).isTrue();
    }

    @Test
    void 凹んだ多角形のくぼみの点を含まない() {
        // U の字: 経度 139〜142、緯度 35〜38 のうち、経度 140〜141・緯度 36〜38 がくぼみ
        GeoPolygon polygon =
                new GeoPolygon(List.of(ring(139, 35, 142, 35, 142, 38, 141, 38, 141, 36, 140, 36, 140, 38, 139, 38)));

        assertThat(polygon.contains(at(37, 140.5))).as("くぼみ").isFalse();
        assertThat(polygon.contains(at(37, 139.5))).as("左の腕").isTrue();
        assertThat(polygon.contains(at(37, 141.5))).as("右の腕").isTrue();
        assertThat(polygon.contains(at(35.5, 140.5))).as("底").isTrue();
    }

    @Test
    void 外接矩形の外の点を含まない() {
        GeoPolygon polygon = new GeoPolygon(List.of(square(139, 35, 140, 36)));

        assertThat(polygon.contains(at(20, 125))).isFalse();
    }

    @Test
    void 範囲は外周が収まる外接矩形() {
        GeoPolygon polygon = new GeoPolygon(List.of(ring(139, 35, 142, 35.5, 141, 38)));

        assertThat(polygon.extent()).isEqualTo(new MapExtent(35, 139, 38, 142));
    }

    @Test
    void 閉じていない環を拒否する() {
        List<Coordinates> open = List.of(at(35, 139), at(35, 140), at(36, 140), at(36, 139));

        assertThatIllegalArgumentException().isThrownBy(() -> new GeoPolygon(List.of(open)));
    }

    @Test
    void 点が4つ未満の環を拒否する() {
        List<Coordinates> tooFew = List.of(at(35, 139), at(35, 140), at(35, 139));

        assertThatIllegalArgumentException().isThrownBy(() -> new GeoPolygon(List.of(tooFew)));
    }

    @Test
    void 穴の環も検査する() {
        List<Coordinates> tooFew = List.of(at(35.4, 139.4), at(35.4, 139.6), at(35.4, 139.4));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GeoPolygon(List.of(square(139, 35, 140, 36), tooFew)));
    }

    @Test
    void 環が0個の多角形を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> new GeoPolygon(List.of()));
    }

    @Test
    void 渡したリストを後で変えても多角形は変わらない() {
        List<List<Coordinates>> rings = new ArrayList<>(List.of(square(139, 35, 140, 36)));
        GeoPolygon polygon = new GeoPolygon(rings);

        rings.add(square(139.4, 35.4, 139.6, 35.6));

        assertThat(polygon.rings()).hasSize(1);
        assertThat(polygon.contains(at(35.5, 139.5))).isTrue();
    }
}
