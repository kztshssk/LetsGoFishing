package com.letsgofishing.spots;

/// 地図の範囲（度）。南・西・北・東の端で囲む矩形で、地図の初期範囲として地図をこの範囲へ移すのに使う（spot-registry 要件 9.3）。
///
/// 日本の区域だけを扱うので日付変更線をまたがない。そのため常に `south ≤ north`、`west ≤ east` を守る。
///
/// @param south 南の端の緯度（-90〜90）
/// @param west 西の端の経度（-180〜180）
/// @param north 北の端の緯度（-90〜90）
/// @param east 東の端の経度（-180〜180）
public record MapExtent(double south, double west, double north, double east) {

    private static final double MAX_LATITUDE_DEG = 90;
    private static final double MAX_LONGITUDE_DEG = 180;

    /// @throws IllegalArgumentException 緯度・経度の範囲外か数でない値、南が北より大きい、または西が東より大きい
    public MapExtent {
        requireInRange("south", south, MAX_LATITUDE_DEG);
        requireInRange("north", north, MAX_LATITUDE_DEG);
        requireInRange("west", west, MAX_LONGITUDE_DEG);
        requireInRange("east", east, MAX_LONGITUDE_DEG);
        if (south > north) {
            throw new IllegalArgumentException("south must not exceed north: " + south + " > " + north);
        }
        if (west > east) {
            throw new IllegalArgumentException("west must not exceed east: " + west + " > " + east);
        }
    }

    private static void requireInRange(String name, double value, double limit) {
        if (!Double.isFinite(value) || value < -limit || value > limit) {
            throw new IllegalArgumentException(name + " must be between " + -limit + " and " + limit + ": " + value);
        }
    }
}
