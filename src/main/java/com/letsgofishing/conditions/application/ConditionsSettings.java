package com.letsgofishing.conditions.application;

import java.time.Duration;
import java.util.Objects;

/**
 * ユースケースが使う設定値。{@code config} で {@code letsgofishing.conditions.*} から作って渡す（値の検証は起動時に済んでいる）。
 *
 * @param forecastTtl 気象・波の予報の保存期間（marine-conditions 要件 7.2）
 * @param staleAllowance 予報を取り直せないとき（再取得を控えている間か、取得に失敗した後）、保存していた予報で代用してよい、取得からの期間（marine-conditions 要件 7.6）
 * @param failureBackoff 取得に失敗した後、同じソースに問い合わせを控える期間
 * @param tideNotPublishedTtl 潮位表が掲載されていないことを記録しておく期間（marine-conditions 要件 7.5）
 * @param waveForecastPointWarningDistanceKm 波の予報地点を遠方の予報地点とみなす距離（km、marine-conditions 要件 3.3）
 * @param stationMaxDistanceKm 最寄りの潮位観測地点として選ぶ上限の距離（km、marine-conditions 要件 4.3）
 */
public record ConditionsSettings(
        Duration forecastTtl,
        Duration staleAllowance,
        Duration failureBackoff,
        Duration tideNotPublishedTtl,
        double waveForecastPointWarningDistanceKm,
        double stationMaxDistanceKm) {

    public ConditionsSettings {
        Objects.requireNonNull(forecastTtl, "forecastTtl must not be null");
        Objects.requireNonNull(staleAllowance, "staleAllowance must not be null");
        Objects.requireNonNull(failureBackoff, "failureBackoff must not be null");
        Objects.requireNonNull(tideNotPublishedTtl, "tideNotPublishedTtl must not be null");
    }
}
