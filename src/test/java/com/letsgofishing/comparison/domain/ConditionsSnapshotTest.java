package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.DailyValues;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.core.Coordinates;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 上流の写し（比較対象の釣り場、条件データ）が値をそのまま持ち、リストを変更できない形で持つことを確かめる
/// （spot-comparison design「ComparedSpot・ConditionsSnapshot（写し）」）。
class ConditionsSnapshotTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 21);
    private static final ZonedDateTime NOW = DAY.atTime(9, 0).atZone(TOKYO);

    @Test
    void 比較対象の釣り場の写しは地点コードがなくても作れる() {
        Coordinates mera = new Coordinates(34.92, 139.83);

        ComparedSpot spot = new ComparedSpot("布良", mera, SpotType.ROCKY, 180, null);

        assertThat(spot.name()).isEqualTo("布良");
        assertThat(spot.location()).isEqualTo(mera);
        assertThat(spot.type()).isEqualTo(SpotType.ROCKY);
        assertThat(spot.seawardBearingDeg()).isEqualTo(180);
        assertThat(spot.tideStationCode()).isNull();
    }

    @Test
    void 条件データの写しはリストを変更できない形で持ち値がない項目はnullのまま持つ() {
        HourlyValues hour = new HourlyValues(NOW, 3.0, null, null, 0.0, 1, null, null, null, null, null, null, 120.0);
        TideEvent high = new TideEvent(NOW.plusHours(2), 150.0);
        DailyValues day = new DailyValues(
                DAY, new ArrayList<>(List.of(high)), new ArrayList<>(), true, null, null, TidePhase.OOSHIO);
        Attribution jma = new Attribution("気象庁", URI.create("https://www.jma.go.jp/"), null);
        SourceSnapshot ok = new SourceSnapshot(SourceState.OK, NOW, false, null);
        SourceSnapshot missing = new SourceSnapshot(SourceState.MISSING, null, false, SourceProblem.TIMEOUT);
        SourceSnapshot fallback = new SourceSnapshot(SourceState.FALLBACK, NOW, true, SourceProblem.NO_STATION_NEARBY);
        List<HourlyValues> hourly = new ArrayList<>(List.of(hour));
        List<Attribution> attributions = new ArrayList<>(List.of(jma));

        ConditionsSnapshot snapshot = new ConditionsSnapshot(
                hourly,
                new ArrayList<>(List.of(day)),
                ok,
                missing,
                fallback,
                null,
                false,
                TideDatum.MEAN_SEA_LEVEL,
                SourceProblem.NO_STATION_NEARBY,
                attributions);
        hourly.clear();
        attributions.clear();

        assertThat(snapshot.hourly()).containsExactly(hour);
        assertThat(snapshot.attributions()).containsExactly(jma);
        assertThat(snapshot.daily().getFirst().highTides()).containsExactly(high);
        assertThat(snapshot.daily().getFirst().sunrise()).isNull();
        assertThat(snapshot.waveForecastPointDistanceKm()).isNull();
        assertThat(snapshot.tide().state()).isEqualTo(SourceState.FALLBACK);
        assertThat(snapshot.tideFallbackReason()).isEqualTo(SourceProblem.NO_STATION_NEARBY);
        assertThatThrownBy(() -> snapshot.hourly().add(hour)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.daily().getFirst().lowTides().add(high))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
