package com.letsgofishing.comparison.domain;

import java.time.LocalTime;
import java.util.Objects;

/// 表示の設定。比較画面の表示と条件データの要求の仕方を、Spring に依存しない素の Java で持つ（spot-comparison 要件 9.2）。
///
/// 約束: `daytimeStart` は `daytimeEnd` より前、`maxSpots` と `maxConcurrentRequests` は 1 以上。違えば
/// [IllegalArgumentException]。設定（`ComparisonProperties`）の検証を通った値から作るので、通常は起こらない
/// （spot-comparison design「TimeSlotSelector」）。
///
/// @param maxSpots 表示上限。比較画面に表示する釣り場の数の上限（spot-comparison 要件 1.4）
/// @param daytimeStart 表示範囲「日中」の開始の時刻（含む、spot-comparison 要件 2.6）
/// @param daytimeEnd 表示範囲「日中」の終了の時刻（含む、spot-comparison 要件 2.6）
/// @param maxConcurrentRequests 同時に要求する釣り場数の上限（spot-comparison 要件 11.2）
public record DisplaySettings(int maxSpots, LocalTime daytimeStart, LocalTime daytimeEnd, int maxConcurrentRequests) {

    public DisplaySettings {
        Objects.requireNonNull(daytimeStart, "daytimeStart must not be null");
        Objects.requireNonNull(daytimeEnd, "daytimeEnd must not be null");
        if (maxSpots < 1) {
            throw new IllegalArgumentException("maxSpots は 1 以上にしてください: " + maxSpots);
        }
        if (maxConcurrentRequests < 1) {
            throw new IllegalArgumentException("maxConcurrentRequests は 1 以上にしてください: " + maxConcurrentRequests);
        }
        if (!daytimeStart.isBefore(daytimeEnd)) {
            throw new IllegalArgumentException(
                    "daytimeStart は daytimeEnd より前にしてください: " + daytimeStart + " / " + daytimeEnd);
        }
    }
}
