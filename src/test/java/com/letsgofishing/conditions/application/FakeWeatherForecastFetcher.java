package com.letsgofishing.conditions.application;

import com.letsgofishing.conditions.domain.WeatherSeries;
import com.letsgofishing.core.Coordinates;
import java.time.LocalDate;

/** テスト用の {@link WeatherForecastFetcher}。振る舞いは {@link FakeForecastFetcher} を参照。 */
final class FakeWeatherForecastFetcher extends FakeForecastFetcher<WeatherSeries> implements WeatherForecastFetcher {

    @Override
    public FetchResult<WeatherSeries> fetch(Coordinates location, LocalDate startDate, LocalDate endDate) {
        return next(location, startDate, endDate);
    }
}
