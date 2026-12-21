package com.letsgofishing.comparison.adapter.out.conditions;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.application.ConditionsSource;
import com.letsgofishing.comparison.domain.ConditionsSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.DailyValues;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.conditions.ConditionsQuery;
import com.letsgofishing.conditions.DailyConditions;
import com.letsgofishing.conditions.HourlyConditions;
import com.letsgofishing.conditions.InvalidConditionsQueryException;
import com.letsgofishing.conditions.MarineConditions;
import com.letsgofishing.conditions.MarineConditionsUseCase;
import com.letsgofishing.conditions.SourceStatus;
import com.letsgofishing.core.Coordinates;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/// 出力 port [ConditionsSource] の、conditions の [MarineConditionsUseCase] による実装（spot-comparison 要件 7.4、
/// design「SpotSourceAdapter・ConditionsSourceAdapter」）。
///
/// - 値がない項目は null のまま写し、0 や番兵値にしない
/// - 列挙は `default` のない `switch` 式で写す。conditions に値が増えたら、実行時ではなくコンパイルで失敗させるため
/// - 例外は投げず、[ConditionsLookup.Unavailable] にする。1 釣り場の失敗で比較一覧全体を失敗させないため
///   （error-handling.md「一部だけの失敗」）
///     - 要求の検証の業務例外（[InvalidConditionsQueryException]。釣り場の座標が対象範囲の外など）は、エラーコードを添えて DEBUG
///     - そのほかの実行時例外（DB の接続断など）は、本来起こらない失敗なので ERROR をスタックトレース付きで 1 回出す
/// - ログの対象は座標と期間だけにし、釣り場の名前・メモは出さない（引数にも持たない）
@Component
public class ConditionsSourceAdapter implements ConditionsSource {

    private static final Logger log = LoggerFactory.getLogger(ConditionsSourceAdapter.class);

    private final MarineConditionsUseCase marineConditions;

    ConditionsSourceAdapter(MarineConditionsUseCase marineConditions) {
        this.marineConditions = marineConditions;
    }

    @Override
    public ConditionsLookup find(
            Coordinates location, @Nullable String tideStationCode, LocalDate startDate, LocalDate endDate) {
        try {
            var conditions = marineConditions.get(new ConditionsQuery(location, startDate, endDate, tideStationCode));
            return new ConditionsLookup.Found(toSnapshot(conditions));
        } catch (InvalidConditionsQueryException e) {
            log.debug(
                    "Conditions rejected the query ({}), row is unavailable: latitude={} longitude={} startDate={} endDate={}",
                    e.code(),
                    location.latitude(),
                    location.longitude(),
                    startDate,
                    endDate);
            return new ConditionsLookup.Unavailable();
        } catch (RuntimeException e) {
            log.error(
                    "Conditions failed unexpectedly, row is unavailable: latitude={} longitude={} startDate={} endDate={}",
                    location.latitude(),
                    location.longitude(),
                    startDate,
                    endDate,
                    e);
            return new ConditionsLookup.Unavailable();
        }
    }

    private static ConditionsSnapshot toSnapshot(MarineConditions conditions) {
        var statuses = conditions.statuses();
        var wavePoint = conditions.waveForecastPoint();
        var tide = conditions.tide();
        return new ConditionsSnapshot(
                conditions.hourly().stream()
                        .map(ConditionsSourceAdapter::toHourlyValues)
                        .toList(),
                conditions.daily().stream()
                        .map(ConditionsSourceAdapter::toDailyValues)
                        .toList(),
                toSourceSnapshot(statuses.weather()),
                toSourceSnapshot(statuses.waves()),
                toSourceSnapshot(statuses.tide()),
                wavePoint.distanceKm(),
                wavePoint.farFromLocation(),
                tide.datum() == null ? null : toTideDatum(tide.datum()),
                tide.fallbackReason() == null ? null : toSourceProblem(tide.fallbackReason()),
                conditions.attributions().stream()
                        .map(ConditionsSourceAdapter::toAttribution)
                        .toList());
    }

    private static HourlyValues toHourlyValues(HourlyConditions hourly) {
        return new HourlyValues(
                hourly.time(),
                hourly.windSpeedMs(),
                hourly.windDirectionDeg(),
                hourly.windGustMs(),
                hourly.precipitationMm(),
                hourly.weatherCode(),
                hourly.waveHeightM(),
                hourly.waveDirectionDeg(),
                hourly.wavePeriodS(),
                hourly.swellWaveHeightM(),
                hourly.swellWaveDirectionDeg(),
                hourly.swellWavePeriodS(),
                hourly.tideCm());
    }

    private static DailyValues toDailyValues(DailyConditions daily) {
        return new DailyValues(
                daily.date(),
                toTideEvents(daily.highTides()),
                toTideEvents(daily.lowTides()),
                daily.tideEventsEstimated(),
                daily.sunrise(),
                daily.sunset(),
                toTidePhase(daily.tidePhase()));
    }

    private static List<TideEvent> toTideEvents(List<com.letsgofishing.conditions.TideEvent> events) {
        return events.stream()
                .map(event -> new TideEvent(event.time(), event.tideCm()))
                .toList();
    }

    private static SourceSnapshot toSourceSnapshot(SourceStatus status) {
        return new SourceSnapshot(
                toSourceState(status.state()),
                status.fetchedAt(),
                status.stale(),
                status.problem() == null ? null : toSourceProblem(status.problem()));
    }

    private static Attribution toAttribution(com.letsgofishing.conditions.Attribution attribution) {
        return new Attribution(attribution.text(), attribution.link(), attribution.license());
    }

    private static TidePhase toTidePhase(com.letsgofishing.conditions.TidePhase phase) {
        return switch (phase) {
            case OOSHIO -> TidePhase.OOSHIO;
            case NAKASHIO -> TidePhase.NAKASHIO;
            case KOSHIO -> TidePhase.KOSHIO;
            case NAGASHIO -> TidePhase.NAGASHIO;
            case WAKASHIO -> TidePhase.WAKASHIO;
        };
    }

    private static TideDatum toTideDatum(com.letsgofishing.conditions.TideDatum datum) {
        return switch (datum) {
            case TIDE_TABLE_DATUM -> TideDatum.TIDE_TABLE_DATUM;
            case MEAN_SEA_LEVEL -> TideDatum.MEAN_SEA_LEVEL;
        };
    }

    private static SourceState toSourceState(com.letsgofishing.conditions.SourceState state) {
        return switch (state) {
            case OK -> SourceState.OK;
            case MISSING -> SourceState.MISSING;
            case FALLBACK -> SourceState.FALLBACK;
        };
    }

    private static SourceProblem toSourceProblem(com.letsgofishing.conditions.SourceProblem problem) {
        return switch (problem) {
            case TIMEOUT -> SourceProblem.TIMEOUT;
            case RATE_LIMITED -> SourceProblem.RATE_LIMITED;
            case UPSTREAM_ERROR -> SourceProblem.UPSTREAM_ERROR;
            case MALFORMED_RESPONSE -> SourceProblem.MALFORMED_RESPONSE;
            case BACKING_OFF -> SourceProblem.BACKING_OFF;
            case NO_STATION_NEARBY -> SourceProblem.NO_STATION_NEARBY;
            case NOT_PUBLISHED -> SourceProblem.NOT_PUBLISHED;
            case INCOMPLETE_TABLE -> SourceProblem.INCOMPLETE_TABLE;
        };
    }
}
