package com.letsgofishing.comparison;

import java.time.ZonedDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// 行の日別の要約。選んだ日付の日の出・日の入り、潮回り、満潮・干潮と潮位の基準面。
///
/// リストは変更できない形で持つ。潮汐データがなければ基準面は null、満潮・干潮は空（spot-comparison 要件 4.1、4.6）。
///
/// @param sunrise 日の出（Asia/Tokyo）。値がなければ null
/// @param sunset 日の入り（Asia/Tokyo）。値がなければ null
/// @param tidePhase 潮回り
/// @param tideDatum 潮位の基準面。潮汐データがなければ null
/// @param highTides 選んだ日付の満潮。時刻の昇順
/// @param lowTides 選んだ日付の干潮。時刻の昇順
/// @param tideEventsEstimated 満潮・干潮を代替の潮位の極値から推定したなら true（spot-comparison 要件 4.3）
public record DaySummary(
        @Nullable ZonedDateTime sunrise,
        @Nullable ZonedDateTime sunset,
        TidePhase tidePhase,
        @Nullable TideDatum tideDatum,
        List<TideEvent> highTides,
        List<TideEvent> lowTides,
        boolean tideEventsEstimated) {

    public DaySummary {
        highTides = List.copyOf(highTides);
        lowTides = List.copyOf(lowTides);
    }
}
