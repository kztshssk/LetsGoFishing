package com.letsgofishing.comparison.adapter.out.conditions;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.application.ConditionsSource.ConditionsLookup;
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
import com.letsgofishing.conditions.SourceStatuses;
import com.letsgofishing.conditions.StationSelection;
import com.letsgofishing.conditions.TideInfo;
import com.letsgofishing.conditions.TideSource;
import com.letsgofishing.conditions.TideStationRef;
import com.letsgofishing.conditions.WaveForecastPoint;
import com.letsgofishing.core.Coordinates;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/// conditions の条件データを全項目写し、取得できない場合を例外にせず「取得できなかった」にすることを確かめる
/// （spot-comparison 要件 7.4、design「SpotSourceAdapter・ConditionsSourceAdapter」）。
class ConditionsSourceAdapterTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Coordinates MERA = new Coordinates(34.92, 139.83);
    private static final LocalDate START = LocalDate.of(2026, 12, 22);
    private static final LocalDate END = LocalDate.of(2026, 12, 25);
    private static final ZonedDateTime T0 = START.atStartOfDay(TOKYO);
    private static final URI LINK = URI.create("https://open-meteo.com/");

    @Test
    void 条件データの全項目を写す() {
        var upstream = new MarineConditions(
                MarineConditions.SCHEMA_VERSION,
                new ConditionsQuery(MERA, START, END, "MR"),
                List.of(
                        new HourlyConditions(
                                T0, 4.5, 180.0, 7.2, 0.5, 3, 9.5, 1.2, 170.0, 8.0, 0.8, 160.0, 11.0, 120.0),
                        new HourlyConditions(
                                T0.plusHours(1),
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null)),
                List.of(
                        new DailyConditions(
                                START,
                                List.of(new com.letsgofishing.conditions.TideEvent(T0.plusHours(5), 150.0)),
                                List.of(new com.letsgofishing.conditions.TideEvent(T0.plusHours(11), 20.0)),
                                true,
                                T0.plusHours(6).plusMinutes(40),
                                T0.plusHours(16).plusMinutes(35),
                                12.3,
                                com.letsgofishing.conditions.TidePhase.NAKASHIO),
                        new DailyConditions(
                                START.plusDays(1),
                                List.of(),
                                List.of(),
                                false,
                                null,
                                null,
                                13.3,
                                com.letsgofishing.conditions.TidePhase.OOSHIO)),
                new SourceStatuses(
                        new SourceStatus(com.letsgofishing.conditions.SourceState.OK, T0.minusHours(1), false, null),
                        new SourceStatus(
                                com.letsgofishing.conditions.SourceState.OK,
                                T0.minusHours(5),
                                true,
                                com.letsgofishing.conditions.SourceProblem.TIMEOUT),
                        new SourceStatus(
                                com.letsgofishing.conditions.SourceState.FALLBACK,
                                T0.minusHours(2),
                                false,
                                com.letsgofishing.conditions.SourceProblem.NOT_PUBLISHED)),
                new WaveForecastPoint(new Coordinates(34.8, 139.8), 13.6, true),
                new TideInfo(
                        TideSource.OPEN_METEO_SEA_LEVEL,
                        com.letsgofishing.conditions.TideDatum.MEAN_SEA_LEVEL,
                        new TideStationRef("MR", "布良", new Coordinates(34.92, 139.83), 0.1),
                        StationSelection.SPECIFIED,
                        com.letsgofishing.conditions.SourceProblem.NOT_PUBLISHED),
                List.of(
                        new com.letsgofishing.conditions.Attribution(
                                "open-meteo-marine", "Weather data by Open-Meteo.com", LINK, "CC BY 4.0"),
                        new com.letsgofishing.conditions.Attribution(
                                "jma-tide-table", "気象庁 潮位表", URI.create("https://www.jma.go.jp/"), null)));
        var useCase = new RecordingUseCase(query -> upstream);
        var adapter = new ConditionsSourceAdapter(useCase);

        var lookup = adapter.find(MERA, "MR", START, END);

        assertThat(useCase.queries).containsExactly(new ConditionsQuery(MERA, START, END, "MR"));
        assertThat(lookup)
                .isEqualTo(new ConditionsLookup.Found(new ConditionsSnapshot(
                        List.of(
                                new HourlyValues(T0, 4.5, 180.0, 7.2, 0.5, 3, 1.2, 170.0, 8.0, 0.8, 160.0, 11.0, 120.0),
                                new HourlyValues(
                                        T0.plusHours(1),
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null)),
                        List.of(
                                new DailyValues(
                                        START,
                                        List.of(new TideEvent(T0.plusHours(5), 150.0)),
                                        List.of(new TideEvent(T0.plusHours(11), 20.0)),
                                        true,
                                        T0.plusHours(6).plusMinutes(40),
                                        T0.plusHours(16).plusMinutes(35),
                                        TidePhase.NAKASHIO),
                                new DailyValues(
                                        START.plusDays(1), List.of(), List.of(), false, null, null, TidePhase.OOSHIO)),
                        new SourceSnapshot(SourceState.OK, T0.minusHours(1), false, null),
                        new SourceSnapshot(SourceState.OK, T0.minusHours(5), true, SourceProblem.TIMEOUT),
                        new SourceSnapshot(SourceState.FALLBACK, T0.minusHours(2), false, SourceProblem.NOT_PUBLISHED),
                        13.6,
                        true,
                        TideDatum.MEAN_SEA_LEVEL,
                        SourceProblem.NOT_PUBLISHED,
                        List.of(
                                new Attribution("Weather data by Open-Meteo.com", LINK, "CC BY 4.0"),
                                new Attribution("気象庁 潮位表", URI.create("https://www.jma.go.jp/"), null)))));
    }

    @Test
    void 値のない項目はnullのまま写す() {
        var upstream = conditions(
                missing(),
                new WaveForecastPoint(null, null, false),
                new TideInfo(TideSource.NONE, null, null, StationSelection.NONE, null));
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> upstream));

        var snapshot = snapshotOf(adapter.find(MERA, null, START, END));

        assertThat(snapshot.weather()).isEqualTo(new SourceSnapshot(SourceState.MISSING, null, false, null));
        assertThat(snapshot.waveForecastPointDistanceKm()).isNull();
        assertThat(snapshot.farFromLocation()).isFalse();
        assertThat(snapshot.tideDatum()).isNull();
        assertThat(snapshot.tideFallbackReason()).isNull();
    }

    @ParameterizedTest
    @EnumSource(com.letsgofishing.conditions.TidePhase.class)
    void 上流の潮回りは同じ名前の潮回りに写る(com.letsgofishing.conditions.TidePhase upstream) {
        var daily = new DailyConditions(START, List.of(), List.of(), false, null, null, 0.0, upstream);
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> conditions(List.of(daily))));

        assertThat(snapshotOf(adapter.find(MERA, null, START, END)).daily())
                .singleElement()
                .extracting(DailyValues::tidePhase)
                .isEqualTo(TidePhase.valueOf(upstream.name()));
    }

    @ParameterizedTest
    @EnumSource(com.letsgofishing.conditions.TideDatum.class)
    void 上流の基準面は同じ名前の基準面に写る(com.letsgofishing.conditions.TideDatum upstream) {
        var upstreamConditions = conditions(
                missing(),
                new WaveForecastPoint(null, null, false),
                new TideInfo(TideSource.JMA_TIDE_TABLE, upstream, null, StationSelection.NEAREST, null));
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> upstreamConditions));

        assertThat(snapshotOf(adapter.find(MERA, null, START, END)).tideDatum())
                .isEqualTo(TideDatum.valueOf(upstream.name()));
    }

    @ParameterizedTest
    @EnumSource(com.letsgofishing.conditions.SourceState.class)
    void 上流の取得状態は同じ名前の取得状態に写る(com.letsgofishing.conditions.SourceState upstream) {
        var status = new SourceStatus(upstream, null, false, null);
        var upstreamConditions = conditions(
                new SourceStatuses(status, status, status),
                new WaveForecastPoint(null, null, false),
                new TideInfo(TideSource.NONE, null, null, StationSelection.NONE, null));
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> upstreamConditions));

        var snapshot = snapshotOf(adapter.find(MERA, null, START, END));

        var expected = SourceState.valueOf(upstream.name());
        assertThat(List.of(
                        snapshot.weather().state(),
                        snapshot.waves().state(),
                        snapshot.tide().state()))
                .containsOnly(expected);
    }

    @ParameterizedTest
    @EnumSource(com.letsgofishing.conditions.SourceProblem.class)
    void 上流の理由は同じ名前の理由に写る(com.letsgofishing.conditions.SourceProblem upstream) {
        var status = new SourceStatus(com.letsgofishing.conditions.SourceState.MISSING, null, false, upstream);
        var upstreamConditions = conditions(
                new SourceStatuses(status, status, status),
                new WaveForecastPoint(null, null, false),
                new TideInfo(TideSource.OPEN_METEO_SEA_LEVEL, null, null, StationSelection.NONE, upstream));
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> upstreamConditions));

        var snapshot = snapshotOf(adapter.find(MERA, null, START, END));

        var expected = SourceProblem.valueOf(upstream.name());
        assertThat(List.of(
                        snapshot.weather().problem(),
                        snapshot.waves().problem(),
                        snapshot.tide().problem(),
                        snapshot.tideFallbackReason()))
                .containsOnly(expected);
    }

    @Test
    void 要求の検証の業務例外は取得できなかったにする() {
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> {
            throw new InvalidConditionsQueryException(
                    InvalidConditionsQueryException.OUT_OF_AREA, "location is out of area");
        }));

        assertThat(adapter.find(MERA, null, START, END)).isEqualTo(new ConditionsLookup.Unavailable());
    }

    @Test
    void 想定外の実行時例外は投げ直さず取得できなかったにする() {
        var adapter = new ConditionsSourceAdapter(new RecordingUseCase(query -> {
            throw new IllegalStateException("database is down");
        }));

        assertThat(adapter.find(MERA, null, START, END)).isEqualTo(new ConditionsLookup.Unavailable());
    }

    private static ConditionsSnapshot snapshotOf(ConditionsLookup lookup) {
        assertThat(lookup).isInstanceOf(ConditionsLookup.Found.class);
        return ((ConditionsLookup.Found) lookup).snapshot();
    }

    private static SourceStatuses missing() {
        var status = new SourceStatus(com.letsgofishing.conditions.SourceState.MISSING, null, false, null);
        return new SourceStatuses(status, status, status);
    }

    private static MarineConditions conditions(List<DailyConditions> daily) {
        return conditions(
                daily,
                missing(),
                new WaveForecastPoint(null, null, false),
                new TideInfo(TideSource.NONE, null, null, StationSelection.NONE, null));
    }

    private static MarineConditions conditions(SourceStatuses statuses, WaveForecastPoint point, TideInfo tide) {
        return conditions(List.of(), statuses, point, tide);
    }

    private static MarineConditions conditions(
            List<DailyConditions> daily, SourceStatuses statuses, WaveForecastPoint point, TideInfo tide) {
        return new MarineConditions(
                MarineConditions.SCHEMA_VERSION,
                new ConditionsQuery(MERA, START, END, null),
                List.of(),
                daily,
                statuses,
                point,
                tide,
                List.of());
    }

    /// 受けた要求を記録し、与えた関数で応答する入力 port。
    private static final class RecordingUseCase implements MarineConditionsUseCase {

        private final Function<ConditionsQuery, MarineConditions> response;
        private final List<ConditionsQuery> queries = new ArrayList<>();

        RecordingUseCase(Function<ConditionsQuery, MarineConditions> response) {
            this.response = response;
        }

        @Override
        public MarineConditions get(ConditionsQuery query) {
            queries.add(query);
            return response.apply(query);
        }

        @Override
        public List<com.letsgofishing.conditions.Attribution> attributions() {
            return List.of();
        }
    }
}
