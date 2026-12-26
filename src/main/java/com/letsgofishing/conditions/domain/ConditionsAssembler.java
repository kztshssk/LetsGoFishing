package com.letsgofishing.conditions.domain;

import com.letsgofishing.conditions.Attribution;
import com.letsgofishing.conditions.ConditionsQuery;
import com.letsgofishing.conditions.DailyConditions;
import com.letsgofishing.conditions.HourlyConditions;
import com.letsgofishing.conditions.MarineConditions;
import com.letsgofishing.conditions.SourceProblem;
import com.letsgofishing.conditions.SourceState;
import com.letsgofishing.conditions.SourceStatus;
import com.letsgofishing.conditions.SourceStatuses;
import com.letsgofishing.conditions.TideDatum;
import com.letsgofishing.conditions.TideEvent;
import com.letsgofishing.conditions.TideInfo;
import com.letsgofishing.conditions.TideSource;
import com.letsgofishing.conditions.WaveForecastPoint;
import com.letsgofishing.core.Coordinates;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * 取得した系列・潮位表と、天文の算出値から、要求の期間の結果を組み立てる。
 *
 * <ul>
 *   <li>時刻の軸は期間内の各日の 0〜23 時（Asia/Tokyo）。系列にない時刻の値は値なし
 *   <li>気温は気象の系列の値をそのまま写す。換算・丸め・体感温度などの導出をしない（marine-conditions 要件 2.5）
 *   <li>潮汐は design の「潮汐の決め方」のとおり。期間内の全日が潮位表からそろうときだけ気象庁の潮位を使い、そうでなければ海洋予報の海面高度（代替）、どちらもなければ値なし。1
 *       つの結果の中でソースを混ぜない
 *   <li>代替の満干は、期間全体の毎時潮位を 1 回で {@link TideExtremaEstimator} に渡して推定する（日の境目の満干を落とさないため）
 *   <li>日の出・日の入り、月齢、潮回りは外部ソースの成否によらず入れる
 *   <li>出典は使ったソースのものだけ
 * </ul>
 *
 * <p>根拠: marine-conditions 要件 1.1、1.2、2.1、2.5、3.2、3.3、5.1〜5.5、8.1、8.4、9.1〜9.3
 */
public final class ConditionsAssembler {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");

    private static final int HOURS_PER_DAY = 24;

    private static final double CM_PER_M = 100.0;

    // 潮位を 0.1 cm 単位に丸める
    private static final double TENTHS_PER_CM = 10.0;

    private final double waveForecastPointWarningDistanceKm;

    /**
     * @param waveForecastPointWarningDistanceKm 波の予報地点を遠方の予報地点とみなす距離（km、marine-conditions 要件 3.3）。設定値 {@code wave-forecast-point-warning-distance-km}
     * @throws IllegalArgumentException 距離が正の有限の数でないとき
     */
    public ConditionsAssembler(double waveForecastPointWarningDistanceKm) {
        if (!Double.isFinite(waveForecastPointWarningDistanceKm) || waveForecastPointWarningDistanceKm <= 0) {
            throw new IllegalArgumentException("waveForecastPointWarningDistanceKm must be a finite positive number: "
                    + waveForecastPointWarningDistanceKm);
        }
        this.waveForecastPointWarningDistanceKm = waveForecastPointWarningDistanceKm;
    }

    /**
     * 結果を組み立てる。
     *
     * @param query 要求（検証済み）
     * @param weather 気象の系列と取得状態
     * @param marine 海洋予報の系列と取得状態
     * @param tideTables 潮位表から読んだ潮汐の材料
     * @return 期間の日数 × 24 件の時間別と、期間の日数分の日別を持つ結果
     * @throws IllegalArgumentException 要求の開始日が終了日より後のとき
     */
    public MarineConditions assemble(
            ConditionsQuery query,
            SourcedSeries<WeatherSeries> weather,
            SourcedSeries<MarineSeries> marine,
            TideTableResult tideTables) {
        LocalDate start = query.startDate();
        LocalDate end = query.endDate();
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("start date must not be after end date: " + start + " > " + end);
        }
        List<LocalDate> dates = start.datesUntil(end.plusDays(1)).toList();
        ResolvedTide resolvedTide = resolveTide(dates, marine, tideTables);

        List<HourlyConditions> hourly = new ArrayList<>(dates.size() * HOURS_PER_DAY);
        for (LocalDate date : dates) {
            for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
                hourly.add(hourly(date.atTime(hour, 0), weather.series(), marine.series(), resolvedTide));
            }
        }
        List<DailyConditions> daily = new ArrayList<>(dates.size());
        for (LocalDate date : dates) {
            daily.add(daily(query.location(), date, resolvedTide));
        }
        return new MarineConditions(
                MarineConditions.SCHEMA_VERSION,
                query,
                hourly,
                daily,
                new SourceStatuses(weather.status(), marine.status(), resolvedTide.status()),
                waveForecastPoint(query.location(), marine.series()),
                resolvedTide.info(),
                attributions(
                        weather.status(), marine.status(), resolvedTide.info().source()));
    }

    private static HourlyConditions hourly(
            LocalDateTime time,
            @Nullable WeatherSeries weatherSeries,
            @Nullable MarineSeries marineSeries,
            ResolvedTide resolvedTide) {
        WeatherSeries.@Nullable Hour w =
                weatherSeries == null ? null : weatherSeries.at(time).orElse(null);
        MarineSeries.@Nullable Hour m =
                marineSeries == null ? null : marineSeries.at(time).orElse(null);
        return new HourlyConditions(
                time.atZone(TOKYO),
                w == null ? null : w.windSpeedMs(),
                w == null ? null : w.windDirectionDeg(),
                w == null ? null : w.windGustMs(),
                w == null ? null : w.precipitationMm(),
                w == null ? null : w.weatherCode(),
                w == null ? null : w.temperatureC(),
                m == null ? null : m.waveHeightM(),
                m == null ? null : m.waveDirectionDeg(),
                m == null ? null : m.wavePeriodS(),
                m == null ? null : m.swellWaveHeightM(),
                m == null ? null : m.swellWaveDirectionDeg(),
                m == null ? null : m.swellWavePeriodS(),
                resolvedTide.hourlyCm().get(time));
    }

    private static DailyConditions daily(Coordinates location, LocalDate date, ResolvedTide resolvedTide) {
        SunMoonCalculator.SunriseSunset sun = SunMoonCalculator.sunTimes(location, date);
        double moonAgeDays = SunMoonCalculator.moonAgeDays(date);
        return new DailyConditions(
                date,
                resolvedTide.highs().getOrDefault(date, List.of()),
                resolvedTide.lows().getOrDefault(date, List.of()),
                resolvedTide.estimated(),
                sun.sunrise(),
                sun.sunset(),
                moonAgeDays,
                TidePhaseTable.of(moonAgeDays));
    }

    private WaveForecastPoint waveForecastPoint(Coordinates location, @Nullable MarineSeries marineSeries) {
        if (marineSeries == null) {
            return WaveForecastPoint.noGridPoint();
        }
        Coordinates gridPoint = marineSeries.gridPoint();
        double distanceKm = GeoDistance.distanceKm(location, gridPoint);
        return new WaveForecastPoint(gridPoint, distanceKm, distanceKm >= waveForecastPointWarningDistanceKm);
    }

    private static List<Attribution> attributions(
            SourceStatus weatherStatus, SourceStatus marineStatus, TideSource tideSource) {
        List<Attribution> attributions = new ArrayList<>();
        if (weatherStatus.state() == SourceState.OK
                || marineStatus.state() == SourceState.OK
                || tideSource == TideSource.OPEN_METEO_SEA_LEVEL) {
            attributions.add(SourceAttributions.OPEN_METEO);
        }
        if (tideSource == TideSource.JMA_TIDE_TABLE) {
            attributions.add(SourceAttributions.JMA_TIDE_TABLE);
        }
        return attributions;
    }

    // ---- 潮汐の決め方

    /** 決めた潮汐。毎時潮位と満干はすべて info のソースから作る。 */
    private record ResolvedTide(
            TideInfo info,
            SourceStatus status,
            Map<LocalDateTime, Double> hourlyCm,
            Map<LocalDate, List<TideEvent>> highs,
            Map<LocalDate, List<TideEvent>> lows,
            boolean estimated) {}

    private static ResolvedTide resolveTide(
            List<LocalDate> dates, SourcedSeries<MarineSeries> marine, TideTableResult tideTables) {
        Optional<ResolvedTide> official = fromTideTables(dates, tideTables);
        if (official.isPresent()) {
            return official.get();
        }
        SourceProblem reason = fallbackReason(tideTables);
        MarineSeries marineSeries = marine.series();
        if (marineSeries != null && hasSeaLevel(dates, marineSeries)) {
            return fromSeaLevel(dates, marineSeries, marine.status(), tideTables, reason);
        }
        return new ResolvedTide(
                new TideInfo(TideSource.NONE, null, tideTables.station(), tideTables.selection(), reason),
                SourceStatus.missing(reason),
                Map.of(),
                Map.of(),
                Map.of(),
                false);
    }

    /** 期間内の全日が潮位表からそろうときだけ、気象庁の潮位にする（marine-conditions 要件 4.4、4.5、5.3）。 */
    private static Optional<ResolvedTide> fromTideTables(List<LocalDate> dates, TideTableResult tideTables) {
        Map<LocalDateTime, Double> hourlyCm = new HashMap<>();
        Map<LocalDate, List<TideEvent>> highs = new HashMap<>();
        Map<LocalDate, List<TideEvent>> lows = new HashMap<>();
        for (LocalDate date : dates) {
            Optional<TideTableYear.Day> found = tideTables.years().stream()
                    .map(year -> year.day(date))
                    .flatMap(Optional::stream)
                    .findFirst();
            if (found.isEmpty() || !found.get().isComplete()) {
                return Optional.empty();
            }
            TideTableYear.Day day = found.get();
            for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
                Integer cm = Objects.requireNonNull(day.tideCm().get(hour));
                hourlyCm.put(date.atTime(hour, 0), cm.doubleValue());
            }
            highs.put(date, day.highTides());
            lows.put(date, day.lowTides());
        }
        return Optional.of(new ResolvedTide(
                new TideInfo(
                        TideSource.JMA_TIDE_TABLE,
                        TideDatum.TIDE_TABLE_DATUM,
                        tideTables.station(),
                        tideTables.selection(),
                        null),
                SourceStatus.ok(tideTables.fetchedAt()),
                hourlyCm,
                highs,
                lows,
                false));
    }

    /** 気象庁の潮位を使えなかった理由。材料に理由がなければ、地点がないか、潮位表が期間の一部しかないかで決める。 */
    private static SourceProblem fallbackReason(TideTableResult tideTables) {
        SourceProblem reason = tideTables.unavailableReason();
        if (reason != null) {
            return reason;
        }
        return tideTables.station() == null ? SourceProblem.NO_STATION_NEARBY : SourceProblem.INCOMPLETE_TABLE;
    }

    private static boolean hasSeaLevel(List<LocalDate> dates, MarineSeries marineSeries) {
        for (LocalDate date : dates) {
            for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
                if (seaLevelCm(marineSeries, date.atTime(hour, 0)) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 海洋予報の海面高度を代替の潮位にし、満干を推定する（marine-conditions 要件 5.1、5.2、5.4）。 */
    private static ResolvedTide fromSeaLevel(
            List<LocalDate> dates,
            MarineSeries marineSeries,
            SourceStatus marineStatus,
            TideTableResult tideTables,
            SourceProblem reason) {
        LocalDate first = dates.getFirst();
        LocalDate last = dates.getLast();
        Map<LocalDateTime, Double> hourlyCm = new HashMap<>();
        for (LocalDate date : dates) {
            for (int hour = 0; hour < HOURS_PER_DAY; hour++) {
                LocalDateTime time = date.atTime(hour, 0);
                Double cm = seaLevelCm(marineSeries, time);
                if (cm != null) {
                    hourlyCm.put(time, cm);
                }
            }
        }

        // 期間の前後 1 日も系列にあれば含め、期間全体を 1 回で渡す。両端は極値にならないので、期間の初日 0 時と最終日 23 時の満干も拾える
        LocalDate seriesStart = first.minusDays(1);
        List<@Nullable Double> series = new ArrayList<>();
        for (LocalDateTime time = seriesStart.atStartOfDay();
                time.isBefore(last.plusDays(2).atStartOfDay());
                time = time.plusHours(1)) {
            series.add(seaLevelCm(marineSeries, time));
        }
        TideExtremaEstimator.Extrema extrema = TideExtremaEstimator.estimate(seriesStart, series);

        return new ResolvedTide(
                new TideInfo(
                        TideSource.OPEN_METEO_SEA_LEVEL,
                        TideDatum.MEAN_SEA_LEVEL,
                        tideTables.station(),
                        tideTables.selection(),
                        reason),
                SourceStatus.fallback(marineStatus, reason),
                hourlyCm,
                byDate(extrema.highs(), dates),
                byDate(extrema.lows(), dates),
                true);
    }

    /**
     * その時刻の海面高度（cm）。m を cm に換算し、浮動小数点の端数（0.29 m → 28.999… cm など）が出ないよう 0.1 cm に丸める。
     */
    private static @Nullable Double seaLevelCm(MarineSeries marineSeries, LocalDateTime time) {
        Double meters =
                marineSeries.at(time).map(MarineSeries.Hour::seaLevelHeightMslM).orElse(null);
        return meters == null ? null : Math.round(meters * CM_PER_M * TENTHS_PER_CM) / TENTHS_PER_CM;
    }

    private static Map<LocalDate, List<TideEvent>> byDate(List<TideEvent> events, List<LocalDate> dates) {
        Map<LocalDate, List<TideEvent>> byDate = new HashMap<>();
        for (TideEvent event : events) {
            LocalDate date = event.time().toLocalDate();
            if (dates.contains(date)) {
                byDate.computeIfAbsent(date, d -> new ArrayList<>()).add(event);
            }
        }
        return byDate;
    }
}
