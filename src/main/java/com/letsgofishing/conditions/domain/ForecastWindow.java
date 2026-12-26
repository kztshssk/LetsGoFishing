package com.letsgofishing.conditions.domain;

import com.letsgofishing.core.Coordinates;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 予報を取得・保存する窓。初日から {@link ConditionsQueryRule#MAX_DAYS_AHEAD} 日後までの 4 日分（今日〜3 日後）。
 *
 * <p>要求の期間ごとでなく常にこの窓で取得し、地点ごとに 1 件保存する。要求の期間は保存した系列から切り出す（marine-conditions 要件 7.1）。
 *
 * @param location 取得する座標
 * @param startDate 窓の初日（取得するときは今日、保存結果では保存した 4 日分の初日）
 */
public record ForecastWindow(Coordinates location, LocalDate startDate) {

    public ForecastWindow {
        Objects.requireNonNull(location, "location must not be null");
        Objects.requireNonNull(startDate, "startDate must not be null");
    }

    /**
     * 指定した日を初日とする窓。
     *
     * @param location 取得する座標
     * @param startDate 初日（Asia/Tokyo の暦日）
     * @return 初日から 3 日後までの窓
     */
    public static ForecastWindow startingOn(Coordinates location, LocalDate startDate) {
        return new ForecastWindow(location, startDate);
    }

    /** 窓の最終日（初日の 3 日後）。 */
    public LocalDate endDate() {
        return startDate.plusDays(ConditionsQueryRule.MAX_DAYS_AHEAD);
    }

    /** 保存のキー（座標を 0.01 度に丸めた値）。 */
    public ForecastKey key() {
        return ForecastKey.of(location);
    }

    /**
     * 要求の期間が予報の取得期間に収まるか。
     *
     * @param requestedStartDate 要求の期間の初日（含む）
     * @param requestedEndDate 要求の期間の最終日（含む）
     * @return 要求の期間の初日・最終日とも窓の中にあれば true
     * @throws IllegalArgumentException 要求の期間の初日が最終日より後のとき
     */
    public boolean covers(LocalDate requestedStartDate, LocalDate requestedEndDate) {
        if (requestedStartDate.isAfter(requestedEndDate)) {
            throw new IllegalArgumentException("requestedStartDate must not be after requestedEndDate: "
                    + requestedStartDate + " > " + requestedEndDate);
        }
        return !requestedStartDate.isBefore(startDate) && !requestedEndDate.isAfter(endDate());
    }
}
