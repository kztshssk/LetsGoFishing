package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 前後の時間内で最も近い時刻の探し方を、近さ、境目ちょうど、時刻なしで確かめる（spot-comparison 要件 5.8、5.10）。
class NearestTimeTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Duration WINDOW = Duration.ofHours(1);

    @Test
    void 前後の時間内で最も近い時刻を返す() {
        List<ZonedDateTime> events = List.of(at(22, 6, 0), at(22, 7, 0), at(22, 17, 0));

        assertThat(NearestTime.within(at(22, 6, 40), events, WINDOW)).contains(at(22, 7, 0));
        assertThat(NearestTime.within(at(22, 6, 10), events, WINDOW)).contains(at(22, 6, 0));
    }

    @Test
    void 最も近い時刻は前後の時間ちょうどを含みそれを超えれば空() {
        List<ZonedDateTime> events = List.of(at(22, 6, 0));

        assertThat(NearestTime.within(at(22, 5, 0), events, WINDOW)).contains(at(22, 6, 0));
        assertThat(NearestTime.within(at(22, 7, 0), events, WINDOW)).contains(at(22, 6, 0));
        assertThat(NearestTime.within(at(22, 7, 1), events, WINDOW)).isEmpty();
    }

    @Test
    void 時刻がなければ最も近い時刻は空() {
        assertThat(NearestTime.within(at(22, 6, 0), List.of(), WINDOW)).isEmpty();
    }

    private static ZonedDateTime at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, TOKYO);
    }
}
