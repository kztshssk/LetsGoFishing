package com.letsgofishing.core;

/**
 * 緯度・経度（度）。地球上の範囲（緯度 -90〜90、経度 -180〜180）だけを守る。
 *
 * <p>範囲外の値は入力検証を通った後では起こらないはずなので、{@link IllegalArgumentException} で拒否する。
 */
public record Coordinates(double latitude, double longitude) {

    private static final double MAX_LATITUDE_DEG = 90;
    private static final double MAX_LONGITUDE_DEG = 180;

    public Coordinates {
        if (!Double.isFinite(latitude) || latitude < -MAX_LATITUDE_DEG || latitude > MAX_LATITUDE_DEG) {
            throw new IllegalArgumentException("latitude must be between -90 and 90: " + latitude);
        }
        if (!Double.isFinite(longitude) || longitude < -MAX_LONGITUDE_DEG || longitude > MAX_LONGITUDE_DEG) {
            throw new IllegalArgumentException("longitude must be between -180 and 180: " + longitude);
        }
    }
}
