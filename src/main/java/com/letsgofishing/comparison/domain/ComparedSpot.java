package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.core.Coordinates;
import org.jspecify.annotations.Nullable;

/// 比較対象の釣り場の写し。比較に使う項目だけを spots の読み取り結果から写したもので、上流から写すのは `adapter/out/spots` だけ
/// （spot-comparison design「ComparedSpot・ConditionsSnapshot（写し）」）。
///
/// @param name 名前
/// @param location 緯度・経度（度）
/// @param type 種別
/// @param seawardBearingDeg 海側の方位（0〜359）。岸から海へ向かう方向で、北 0°・時計回り
/// @param tideStationCode 潮位観測地点コードの上書き。上書きがなければ null（条件データの側で最寄りの地点を選ぶ）
public record ComparedSpot(
        String name,
        Coordinates location,
        SpotType type,
        int seawardBearingDeg,
        @Nullable String tideStationCode) {}
