package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/// 列にする時刻の選び方。選んだ日付の時間帯を、表示間隔と表示範囲で絞って時刻順に並べる（spot-comparison 要件 2.3〜2.6）。
///
/// - 候補は 0〜23 時の正時のうち、時が表示間隔の倍数のもの（3 時間ごとなら 0、3、…、21 時）
/// - 表示範囲が [TimeRange#DAYTIME] なら、日中の開始の時刻以上・終了の時刻以下のものだけ。開始が正時でなければ、その次の正時から
///   （例: 5:00〜19:00 で 3 時間ごとなら 6、9、12、15、18 時）
/// - Asia/Tokyo の時刻で返す。夏時間がないので 1 日は常に 24 時間（spot-comparison design「TimeSlotSelector」）
public final class TimeSlotSelector {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final int HOURS_PER_DAY = 24;

    private TimeSlotSelector() {}

    /// 選んだ日付の列の時刻を返す。
    ///
    /// @return 時刻の昇順。変更できない
    public static List<ZonedDateTime> select(
            LocalDate date, TimeInterval interval, TimeRange range, DisplaySettings display) {
        return candidates(interval)
                .filter(time ->
                        range == TimeRange.ALL_DAY || isDaytime(time, display.daytimeStart(), display.daytimeEnd()))
                .map(time -> ZonedDateTime.of(date, time, TOKYO))
                .toList();
    }

    /// その表示間隔で、日中に入る列の時刻が 1 つ以上あるかを判定する（spot-comparison 要件 9.6）。
    ///
    /// [#select] と同じ候補と同じ日中の判定を使うので、真なら表示範囲「日中」の [#select] は空にならない。
    /// [DisplaySettings] を受け取らないのは、その不変条件と設定の検証の両方から、作る前の値で呼ぶため。
    public static boolean hasDaytimeSlot(TimeInterval interval, LocalTime daytimeStart, LocalTime daytimeEnd) {
        return candidates(interval).anyMatch(time -> isDaytime(time, daytimeStart, daytimeEnd));
    }

    private static Stream<LocalTime> candidates(TimeInterval interval) {
        return IntStream.range(0, HOURS_PER_DAY)
                .filter(hour -> hour % interval.hours() == 0)
                .mapToObj(hour -> LocalTime.of(hour, 0));
    }

    private static boolean isDaytime(LocalTime time, LocalTime daytimeStart, LocalTime daytimeEnd) {
        return !time.isBefore(daytimeStart) && !time.isAfter(daytimeEnd);
    }
}
