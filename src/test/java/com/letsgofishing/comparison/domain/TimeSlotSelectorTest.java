package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// 列にする時刻を、表示間隔と表示範囲の組み合わせと日中の境目で確かめる（spot-comparison 要件 2.3〜2.6）。日中に列があるかの判定が
/// 列の選び方と一致することも確かめる（spot-comparison 要件 9.6）。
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

    @ParameterizedTest
    @CsvSource({"07:00, 08:00, EVERY_THREE_HOURS", "07:10, 07:50, HOURLY", "07:10, 07:50, EVERY_THREE_HOURS"})
    void 日中に表示間隔の倍数の時が入らなければ列がないと判定する(LocalTime start, LocalTime end, TimeInterval interval) {
        assertThat(TimeSlotSelector.hasDaytimeSlot(interval, start, end)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "07:00, 08:00, HOURLY",
        "08:30, 09:00, HOURLY",
        "08:30, 09:00, EVERY_THREE_HOURS",
        "09:00, 09:30, HOURLY",
        "09:00, 09:30, EVERY_THREE_HOURS"
    })
    void 日中の開始と終了の時刻ちょうどの時も列があると判定する(LocalTime start, LocalTime end, TimeInterval interval) {
        assertThat(TimeSlotSelector.hasDaytimeSlot(interval, start, end)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "07:00, 08:00",
        "07:10, 07:50",
        "08:30, 09:00",
        "09:00, 09:30",
        "05:00, 19:00",
        "05:30, 18:30",
        "00:00, 23:59",
        "21:01, 23:59"
    })
    void 列があるかの判定は日中の列の選び方が空でないことと一致する(LocalTime start, LocalTime end) {
        boolean everyInterval = true;
        for (TimeInterval interval : TimeInterval.values()) {
            everyInterval &= TimeSlotSelector.hasDaytimeSlot(interval, start, end);
        }
        if (!everyInterval) {
            // 列がない表示間隔があれば表示の設定を作れないので、select は呼べない（不変条件で防ぐ）
            assertThatThrownBy(() -> display(start, end)).isInstanceOf(IllegalArgumentException.class);
            return;
        }
        DisplaySettings display = display(start, end);
        for (TimeInterval interval : TimeInterval.values()) {
            List<ZonedDateTime> slots = TimeSlotSelector.select(DATE, interval, TimeRange.DAYTIME, display);
            assertThat(TimeSlotSelector.hasDaytimeSlot(interval, start, end)).isEqualTo(!slots.isEmpty());
        }
    }

    private static DisplaySettings display(LocalTime daytimeStart, LocalTime daytimeEnd) {
        return new DisplaySettings(10, daytimeStart, daytimeEnd, 4);
    }

    private static List<Integer> hoursOf(List<ZonedDateTime> slots) {
        return slots.stream().map(ZonedDateTime::getHour).toList();
    }
}
