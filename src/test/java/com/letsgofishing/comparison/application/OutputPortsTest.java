package com.letsgofishing.comparison.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.domain.ComparedSpot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceSnapshot;
import com.letsgofishing.comparison.domain.ConditionsSnapshot.SourceState;
import com.letsgofishing.core.Coordinates;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/// 出力 port の結果の型と、出力 port のフェイクを確かめる（spot-comparison 要件 7.4、11.2、11.3、design「出力 port」）。
///
/// `default` のない switch で両方の場合を扱う [#describe] がコンパイルできること自体が、条件データの結果の網羅性の検査になっている。
class OutputPortsTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Coordinates MERA = new Coordinates(34.92, 139.83);
    private static final Coordinates TATEYAMA = new Coordinates(34.99, 139.86);
    private static final LocalDate START = LocalDate.of(2026, 12, 21);
    private static final LocalDate END = START.plusDays(3);
    private static final ZonedDateTime NOW = START.atTime(9, 0).atZone(TOKYO);

    private static final SourceSnapshot OK = new SourceSnapshot(SourceState.OK, NOW, false, null);
    private static final ConditionsSnapshot SNAPSHOT =
            new ConditionsSnapshot(List.of(), List.of(), OK, OK, OK, 1.5, false, null, null, List.of());

    /// default を書かない switch。条件データの結果の片方を扱わなければコンパイルできない。
    private static String describe(ConditionsSource.ConditionsLookup lookup) {
        return switch (lookup) {
            case ConditionsSource.ConditionsLookup.Found found ->
                "found " + found.snapshot().waveForecastPointDistanceKm();
            case ConditionsSource.ConditionsLookup.Unavailable unavailable -> "unavailable";
        };
    }

    @Test
    void 条件データの結果は見つかったと取得できなかったの2つだけ() {
        Class<?> sealed = ConditionsSource.ConditionsLookup.class;

        assertThat(sealed.isSealed()).isTrue();
        assertThat(Arrays.asList(sealed.getPermittedSubclasses()))
                .containsExactlyInAnyOrder(
                        ConditionsSource.ConditionsLookup.Found.class,
                        ConditionsSource.ConditionsLookup.Unavailable.class);
        assertThat(describe(new ConditionsSource.ConditionsLookup.Found(SNAPSHOT)))
                .isEqualTo("found 1.5");
        assertThat(describe(new ConditionsSource.ConditionsLookup.Unavailable()))
                .isEqualTo("unavailable");
    }

    @Test
    void 見つかった結果は条件データの写しを必須にする() {
        ConditionsSnapshot none = null;

        assertThatThrownBy(() -> new ConditionsSource.ConditionsLookup.Found(none))
                .isInstanceOf(NullPointerException.class);
    }

    // ---- フェイク: 比較対象の釣り場

    @Test
    void 比較対象の釣り場のフェイクは入れた順に返し呼び出しの回数を記録する() {
        ComparedSpot mera = new ComparedSpot("布良", MERA, SpotType.ROCKY, 180, "MR");
        ComparedSpot tateyama = new ComparedSpot("館山", TATEYAMA, SpotType.BREAKWATER, 270, null);
        InMemorySpotSource fake = new InMemorySpotSource().with(mera, tateyama);
        SpotSource port = fake;

        assertThat(port.findComparisonTargets()).containsExactly(mera, tateyama);
        assertThat(new InMemorySpotSource().findComparisonTargets()).isEmpty();
        assertThat(fake.calls()).isEqualTo(1);
    }

    // ---- フェイク: 1 釣り場の条件データ

    @Test
    void 条件データのフェイクは座標ごとの結果を返し呼び出しの引数を記録する() {
        ConditionsSource.ConditionsLookup found = new ConditionsSource.ConditionsLookup.Found(SNAPSHOT);
        ConditionsSource.ConditionsLookup unavailable = new ConditionsSource.ConditionsLookup.Unavailable();
        FakeConditionsSource fake =
                new FakeConditionsSource().willReturn(MERA, found).willReturn(TATEYAMA, unavailable);
        ConditionsSource port = fake;

        assertThat(port.find(MERA, "MR", START, END)).isEqualTo(found);
        assertThat(port.find(TATEYAMA, null, START, END)).isEqualTo(unavailable);
        assertThat(fake.calls())
                .containsExactly(
                        new FakeConditionsSource.Call(MERA, "MR", START, END),
                        new FakeConditionsSource.Call(TATEYAMA, null, START, END));
        assertThat(fake.callCount()).isEqualTo(2);
    }

    @Test
    void 条件データのフェイクは結果を決めていない座標で呼ばれたら例外にする() {
        FakeConditionsSource fake = new FakeConditionsSource();

        assertThatThrownBy(() -> fake.find(MERA, null, START, END)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 条件データのフェイクは同時に呼ばれている数の最大を記録する() throws Exception {
        FakeConditionsSource fake = new FakeConditionsSource()
                .willReturn(MERA, new ConditionsSource.ConditionsLookup.Unavailable())
                .delayEachCall(Duration.ofMillis(200));
        assertThat(fake.maxConcurrentCalls()).isZero();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<ConditionsSource.ConditionsLookup>> futures = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                futures.add(executor.submit(() -> fake.find(MERA, null, START, END)));
            }
            for (Future<ConditionsSource.ConditionsLookup> future : futures) {
                future.get();
            }
        }

        assertThat(fake.callCount()).isEqualTo(3);
        assertThat(fake.maxConcurrentCalls()).isEqualTo(3);
        assertThat(fake.concurrentCalls()).isZero();
    }

    @Test
    void 条件データのフェイクは順に呼ばれたら同時に呼ばれている数の最大を1にする() {
        FakeConditionsSource fake =
                new FakeConditionsSource().willReturn(MERA, new ConditionsSource.ConditionsLookup.Unavailable());

        fake.find(MERA, null, START, END);
        fake.find(MERA, null, START, END);

        assertThat(fake.maxConcurrentCalls()).isEqualTo(1);
    }
}
