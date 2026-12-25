package com.letsgofishing.spots.domain;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import java.util.List;
import java.util.Objects;

/// 多角形。最初の環が外周、残りの環が穴で、都道府県の区域の形を表す（spot-registry design「PrefectureArea と GeoPolygon（domain）」）。
///
/// 各環は閉じていて（最初と最後の点が同じ）、点を 4 つ以上持つ。外接矩形は生成時に 1 回だけ求めて持ち、[#contains(Coordinates)] の先の絞り込みに使う。
/// 判定は経度を x、緯度を y とする平面の計算で行う。日本の範囲では区域の判定に十分で、日付変更線をまたがないため。
///
/// 外接矩形を生成時に求めて持つため、record ではなく不変のクラスにしている。
public final class GeoPolygon {

    private static final int MIN_RING_POINTS = 4;

    private final List<List<Coordinates>> rings;

    private final MapExtent extent;

    /// @param rings 最初が外周、残りが穴の環。渡したリストを後で変えても多角形は変わらない
    /// @throws IllegalArgumentException 環が 0 個、点が 4 つ未満の環がある、または閉じていない環がある
    public GeoPolygon(List<List<Coordinates>> rings) {
        Objects.requireNonNull(rings, "rings must not be null");
        if (rings.isEmpty()) {
            throw new IllegalArgumentException("polygon must have an outer ring");
        }
        this.rings = rings.stream().map(GeoPolygon::validRing).toList();
        this.extent = boundsOf(this.rings.getFirst());
    }

    private static List<Coordinates> validRing(List<Coordinates> ring) {
        List<Coordinates> copy = List.copyOf(ring);
        if (copy.size() < MIN_RING_POINTS) {
            throw new IllegalArgumentException(
                    "ring must have at least " + MIN_RING_POINTS + " points: " + copy.size());
        }
        if (!copy.getFirst().equals(copy.getLast())) {
            throw new IllegalArgumentException("ring must be closed: " + copy.getFirst() + " != " + copy.getLast());
        }
        return copy;
    }

    private static MapExtent boundsOf(List<Coordinates> ring) {
        double south = Double.POSITIVE_INFINITY;
        double west = Double.POSITIVE_INFINITY;
        double north = Double.NEGATIVE_INFINITY;
        double east = Double.NEGATIVE_INFINITY;
        for (Coordinates point : ring) {
            south = Math.min(south, point.latitude());
            north = Math.max(north, point.latitude());
            west = Math.min(west, point.longitude());
            east = Math.max(east, point.longitude());
        }
        return new MapExtent(south, west, north, east);
    }

    /// 環の一覧（最初が外周、残りが穴）。変更できない。
    public List<List<Coordinates>> rings() {
        return rings;
    }

    /// 外周が収まる外接矩形。穴は外周の内にあるので、外周だけで決まる。
    public MapExtent extent() {
        return extent;
    }

    /// 点がこの多角形に含まれるか。外接矩形の外なら `false`。中なら、すべての環の辺に偶奇則（ray casting）を当て、交わる回数が奇数なら含む。
    ///
    /// 穴の中の点は外周と穴の両方と交わるので含まない。境界の線の上の点の結果は約束しない。
    public boolean contains(Coordinates point) {
        double x = point.longitude();
        double y = point.latitude();
        if (y < extent.south() || y > extent.north() || x < extent.west() || x > extent.east()) {
            return false;
        }
        boolean inside = false;
        for (List<Coordinates> ring : rings) {
            for (int i = 1; i < ring.size(); i++) {
                Coordinates from = ring.get(i - 1);
                Coordinates to = ring.get(i);
                if (crosses(from, to, x, y)) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }

    /// 点から x の正の向きへ伸ばした半直線が、辺 `from`〜`to` と交わるか。辺の緯度の範囲を半開区間（点と同じ緯度の端点は下の側とみなす）で扱うので、半直線が頂点を通っても 2 回数えない。
    private static boolean crosses(Coordinates from, Coordinates to, double x, double y) {
        double x1 = from.longitude();
        double y1 = from.latitude();
        double x2 = to.longitude();
        double y2 = to.latitude();
        if ((y1 > y) == (y2 > y)) {
            return false;
        }
        double crossingX = x1 + (y - y1) * (x2 - x1) / (y2 - y1);
        return x < crossingX;
    }

    @Override
    public String toString() {
        return "GeoPolygon[rings=" + rings.size() + ", extent=" + extent + "]";
    }
}
