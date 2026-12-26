package com.letsgofishing.comparison;

/// 16 方位。北から時計回りに 22.5° ずつの方位で、セルの風向の表示に使う（spot-comparison 要件 3.1）。
public enum CompassPoint {
    /// 北。
    N,
    /// 北北東。
    NNE,
    /// 北東。
    NE,
    /// 東北東。
    ENE,
    /// 東。
    E,
    /// 東南東。
    ESE,
    /// 南東。
    SE,
    /// 南南東。
    SSE,
    /// 南。
    S,
    /// 南南西。
    SSW,
    /// 南西。
    SW,
    /// 西南西。
    WSW,
    /// 西。
    W,
    /// 西北西。
    WNW,
    /// 北西。
    NW,
    /// 北北西。
    NNW;

    private static final double FULL_CIRCLE_DEG = 360.0;

    private static final double SECTOR_DEG = FULL_CIRCLE_DEG / 16;

    private static final CompassPoint[] VALUES = values();

    /// 方位（度、北 0°・時計回り）を、それを中心から ±11.25° の範囲に含む 16 方位にする。
    ///
    /// 範囲の境目ちょうどは時計回りの側にする（11.25° → [#NNE]、348.75° → [#N]）。0〜360° の外の角度は 360° で回して扱う
    /// （360° → [#N]、-11.25° → [#NNW]）。
    ///
    /// @throws IllegalArgumentException 角度が有限でない（NaN・無限大）
    public static CompassPoint fromDegrees(double degrees) {
        if (!Double.isFinite(degrees)) {
            throw new IllegalArgumentException("方位が有限ではありません: " + degrees);
        }
        double normalized = ((degrees % FULL_CIRCLE_DEG) + FULL_CIRCLE_DEG) % FULL_CIRCLE_DEG;
        int sector = (int) Math.floor((normalized + SECTOR_DEG / 2) / SECTOR_DEG);
        return VALUES[sector % VALUES.length];
    }
}
