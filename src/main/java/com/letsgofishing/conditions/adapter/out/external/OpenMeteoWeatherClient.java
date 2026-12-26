package com.letsgofishing.conditions.adapter.out.external;

import com.letsgofishing.conditions.adapter.out.external.ExternalFailures.MalformedResponseException;
import com.letsgofishing.conditions.adapter.out.external.OpenMeteoResponses.WeatherForecast;
import com.letsgofishing.conditions.adapter.out.external.OpenMeteoResponses.WeatherHourly;
import com.letsgofishing.conditions.application.FetchResult;
import com.letsgofishing.conditions.application.WeatherForecastFetcher;
import com.letsgofishing.conditions.domain.WeatherSeries;
import com.letsgofishing.core.Coordinates;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Open-Meteo の気象予報の取得（{@link WeatherForecastFetcher} の実装）。風・降水・天気・気温の全変数を 1 回の呼び出しでまとめて取る（marine-conditions 要件 2.1、2.2、2.4）。
 * 気温は単位を指定せず、既定の ℃ で受け取る。
 *
 * <p>値なし（null）はそのまま保ち、0 や番兵値にしない（marine-conditions 要件 2.3）。想定外の形式はソース全体を {@code MALFORMED_RESPONSE} にする（marine-conditions 要件 8.5）。
 * 失敗は例外にせず {@link FetchResult.Failed} で返す（marine-conditions 要件 8.2）。接続先は設定値で差し替えられる（marine-conditions 要件 10.4）。
 */
public class OpenMeteoWeatherClient implements WeatherForecastFetcher {

    /** ログに出すソース名。 */
    static final String SOURCE = "open-meteo-forecast";

    private static final String HOURLY_VARIABLES =
            "wind_speed_10m,wind_direction_10m,wind_gusts_10m,precipitation,weather_code,temperature_2m";

    private final String baseUrl;
    private final ExternalCall call;

    /**
     * @param restClient 時間切れを付けた外部 API 用の RestClient（{@code ConditionsConfig}）
     * @param baseUrl 接続先（{@code letsgofishing.conditions.weather-base-url}）
     * @param timeout 接続と読み取りの時間切れ（{@code letsgofishing.conditions.http-timeout}）
     * @param clock 取得時刻の基準
     */
    public OpenMeteoWeatherClient(RestClient restClient, String baseUrl, Duration timeout, Clock clock) {
        this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        this.call = new ExternalCall(restClient, SOURCE, timeout, clock);
    }

    @Override
    public FetchResult<WeatherSeries> fetch(Coordinates location, LocalDate startDate, LocalDate endDate) {
        String latitude = OpenMeteoParsing.plain(location.latitude());
        String longitude = OpenMeteoParsing.plain(location.longitude());
        URI uri = UriComponentsBuilder.fromUriString(baseUrl)
                .pathSegment("v1", "forecast")
                .queryParam("latitude", latitude)
                .queryParam("longitude", longitude)
                .queryParam("hourly", HOURLY_VARIABLES)
                .queryParam("wind_speed_unit", "ms")
                .queryParam("timezone", "Asia/Tokyo")
                .queryParam("start_date", startDate)
                .queryParam("end_date", endDate)
                .encode()
                .build()
                .toUri();
        String target =
                "latitude=" + latitude + " longitude=" + longitude + " startDate=" + startDate + " endDate=" + endDate;
        return call.get(
                uri,
                WeatherForecast.class,
                OpenMeteoWeatherClient::toSeries,
                series -> series.hours().size(),
                target);
    }

    /** 応答をドメインの系列に変える。必須の項目がない、配列の長さが合わない、時刻が読めないときは形式の誤り。 */
    static WeatherSeries toSeries(WeatherForecast response) {
        WeatherHourly hourly = OpenMeteoParsing.required(response.hourly(), "hourly");
        List<@Nullable String> times = OpenMeteoParsing.required(hourly.time(), "hourly.time");
        int size = times.size();
        List<@Nullable Double> windSpeed = OpenMeteoParsing.sameLength(hourly.windSpeed10m(), "wind_speed_10m", size);
        List<@Nullable Double> windDirection =
                OpenMeteoParsing.sameLength(hourly.windDirection10m(), "wind_direction_10m", size);
        List<@Nullable Double> windGusts = OpenMeteoParsing.sameLength(hourly.windGusts10m(), "wind_gusts_10m", size);
        List<@Nullable Double> precipitation =
                OpenMeteoParsing.sameLength(hourly.precipitation(), "precipitation", size);
        List<@Nullable Integer> weatherCode = OpenMeteoParsing.sameLength(hourly.weatherCode(), "weather_code", size);
        List<@Nullable Double> temperature =
                OpenMeteoParsing.sameLength(hourly.temperature2m(), "temperature_2m", size);

        List<WeatherSeries.Hour> hours = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            hours.add(new WeatherSeries.Hour(
                    OpenMeteoParsing.time(times.get(i), i),
                    windSpeed.get(i),
                    windDirection.get(i),
                    windGusts.get(i),
                    precipitation.get(i),
                    weatherCode.get(i),
                    temperature.get(i)));
        }
        try {
            return new WeatherSeries(hours);
        } catch (IllegalArgumentException e) {
            throw new MalformedResponseException("hourly.time is not in strictly ascending order", e);
        }
    }
}
