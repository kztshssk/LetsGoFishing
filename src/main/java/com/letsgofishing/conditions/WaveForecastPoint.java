package com.letsgofishing.conditions;

import com.letsgofishing.core.Coordinates;
import org.jspecify.annotations.Nullable;
import org.springframework.modulith.NamedInterface;

/**
 * 波の予報地点。波の値がどこの予報かを、格子点の座標・要求の座標からの距離・遠方かどうかで示す。
 *
 * @param gridPoint 海洋予報が実際に値を返した格子点。なければ null
 * @param distanceKm 指定座標から格子点までの大圏距離（km）。格子点がなければ null
 * @param farFromLocation 距離が警告距離以上なら true（波の値は沖合の状況を表す）
 */
@NamedInterface("query")
public record WaveForecastPoint(
        @Nullable Coordinates gridPoint, @Nullable Double distanceKm, boolean farFromLocation) {

    /** 格子点がない（海洋予報の系列がない）ときの予報地点。距離はなく、遠方ともみなさない。 */
    public static WaveForecastPoint noGridPoint() {
        return new WaveForecastPoint(null, null, false);
    }
}
