package com.letsgofishing.spots.domain;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/// 都道府県の区域。地図の初期範囲を決める単位で、ふつうは都道府県の全体（spot-registry 要件 9.3）。
///
/// 本土から遠く離れた島々を持つ都道府県（東京都、鹿児島県、沖縄県）は、本土の側と島々を別の区域に分け、分けた区域に名前を付ける。
/// すべての多角形が収まる範囲は生成時に 1 回だけ求めて持つ。そのため record ではなく不変のクラスにしている。
public final class PrefectureArea {

    private static final Pattern PREFECTURE_CODE = Pattern.compile("\\d{2}");

    private final String prefectureCode;

    private final String prefectureName;

    private final @Nullable String areaName;

    private final List<GeoPolygon> polygons;

    private final MapExtent extent;

    /// @param prefectureCode JIS X 0401 の 2 桁の都道府県コード（`"01"`〜`"47"`）
    /// @param prefectureName 都道府県名（例: `"東京都"`）
    /// @param areaName 分けた区域の名前（例: `"小笠原諸島"`）。分けていない区域（本土の側を含む）は `null`
    /// @param polygons 区域の多角形。1 つ以上。渡したリストを後で変えても区域は変わらない
    /// @throws IllegalArgumentException 都道府県コードが 2 桁の数字でない、都道府県名が空、または多角形が 0 個
    public PrefectureArea(
            String prefectureCode, String prefectureName, @Nullable String areaName, List<GeoPolygon> polygons) {
        Objects.requireNonNull(prefectureCode, "prefectureCode must not be null");
        Objects.requireNonNull(prefectureName, "prefectureName must not be null");
        Objects.requireNonNull(polygons, "polygons must not be null");
        if (!PREFECTURE_CODE.matcher(prefectureCode).matches()) {
            throw new IllegalArgumentException("prefecture code must be 2 digits: '" + prefectureCode + "'");
        }
        if (prefectureName.isBlank()) {
            throw new IllegalArgumentException("prefecture name must not be blank");
        }
        if (polygons.isEmpty()) {
            throw new IllegalArgumentException("prefecture area must have at least one polygon: " + prefectureCode);
        }
        this.prefectureCode = prefectureCode;
        this.prefectureName = prefectureName;
        this.areaName = areaName;
        this.polygons = List.copyOf(polygons);
        this.extent = boundsOf(this.polygons);
    }

    private static MapExtent boundsOf(List<GeoPolygon> polygons) {
        double south = Double.POSITIVE_INFINITY;
        double west = Double.POSITIVE_INFINITY;
        double north = Double.NEGATIVE_INFINITY;
        double east = Double.NEGATIVE_INFINITY;
        for (GeoPolygon polygon : polygons) {
            MapExtent bounds = polygon.extent();
            south = Math.min(south, bounds.south());
            west = Math.min(west, bounds.west());
            north = Math.max(north, bounds.north());
            east = Math.max(east, bounds.east());
        }
        return new MapExtent(south, west, north, east);
    }

    /// JIS X 0401 の 2 桁の都道府県コード。
    public String prefectureCode() {
        return prefectureCode;
    }

    /// 都道府県名。
    public String prefectureName() {
        return prefectureName;
    }

    /// 分けた区域の名前。分けていない区域なら `null`。
    public @Nullable String areaName() {
        return areaName;
    }

    /// 区域の多角形。1 つ以上で、変更できない。
    public List<GeoPolygon> polygons() {
        return polygons;
    }

    /// 点がこの区域に含まれるか。いずれかの多角形が含めば `true`。
    public boolean contains(Coordinates point) {
        for (GeoPolygon polygon : polygons) {
            if (polygon.contains(point)) {
                return true;
            }
        }
        return false;
    }

    /// すべての多角形が収まる範囲。地図の初期範囲として地図をこの範囲へ移す。
    public MapExtent extent() {
        return extent;
    }

    @Override
    public String toString() {
        return "PrefectureArea[" + prefectureCode + " " + prefectureName + (areaName == null ? "" : " " + areaName)
                + ", polygons=" + polygons.size() + ", extent=" + extent + "]";
    }
}
