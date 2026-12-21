package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 列にする時刻を、表示間隔と表示範囲の組み合わせと日中の境目で確かめる（spot-comparison 要件 2.3〜2.6）。
class TimeSlotSelectorTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final LocalDate DATE = LocalDate.of(2026, 12, 22);
    private static final DisplaySettings DISPLAY = display(LocalTime.of(5, 0), LocalTime.of(19, 0));

    @Test
    void 一時間ごとの終日は0時から23時までの24列を昇順に返す() {
        List<ZonedDateTime> slots = TimeSlotSelector.select(DATE, TimeInterval.HOURLY, TimeRange.ALL_DAY, DISPLAY);

        assertThat(slots).hasSize(24);
        assertThat(hoursOf(slots)).isSortedAccordingTo(Integer::compare);
        assertThat(slots.getFirst()).isEqualTo(ZonedDateTime.of(DATE, LocalTime.MIDNIGHT, TOKYO));
        assertThat(slots.getLast()).isEqualTo(ZonedDateTime.of(DATE, LocalTime.of(23, 0), TOKYO));
    }

    @Test
    void 三時間ごとの終日は0時から21時までの8列を返す() {
        List<ZonedDateTime> slots =
                TimeSlotSelector.select(DATE, TimeInterval.EVERY_THREE_HOURS, TimeRange.ALL_DAY, DISPLAY);

        assertThat(hoursOf(slots)).containsExactly(0, 3, 6, 9, 12, 15, 18, 21);
    }

    @Test
    void 日中は開始と終了の時刻を含みその外を含まない() {
        List<ZonedDateTime> slots = TimeSlotSelector.select(DATE, TimeInterval.HOURLY, TimeRange.DAYTIME, DISPLAY);

        assertThat(hoursOf(slots))
                .containsExactly(5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19)
                .doesNotContain(4, 20);
    }

    @Test
    void 日中の開始が正時でなければその次の正時から列にする() {
        DisplaySettings display = display(LocalTime.of(5, 30), LocalTime.of(18, 30));

        List<ZonedDateTime> slots = TimeSlotSelector.select(DATE, TimeInterval.HOURLY, TimeRange.DAYTIME, display);

        assertThat(hoursOf(slots)).startsWith(6).endsWith(18);
    }

    @Test
    void 三時間ごとの日中は日中に入る3の倍数の時だけを返す() {
        List<ZonedDateTime> slots =
                TimeSlotSelector.select(DATE, TimeInterval.EVERY_THREE_HOURS, TimeRange.DAYTIME, DISPLAY);

        assertThat(hoursOf(slots)).containsExactly(6, 9, 12, 15, 18);
    }

    @Test
    void 時刻は選んだ日付のAsiaTokyoで返す() {
        List<ZonedDateTime> slots =
                TimeSlotSelector.select(DATE, TimeInterval.EVERY_THREE_HOURS, TimeRange.ALL_DAY, DISPLAY);

        assertThat(slots).allSatisfy(slot -> {
            assertThat(slot.getZone()).isEqualTo(TOKYO);
            assertThat(slot.toLocalDate()).isEqualTo(DATE);
            assertThat(slot.getMinute()).isZero();
        });
    }

    private static DisplaySettings display(LocalTime daytimeStart, LocalTime daytimeEnd) {
        return new DisplaySettings(10, daytimeStart, daytimeEnd, 4);
    }

    private static List<Integer> hoursOf(List<ZonedDateTime> slots) {
        return slots.stream().map(ZonedDateTime::getHour).toList();
    }
}
