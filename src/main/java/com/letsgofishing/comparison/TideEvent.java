package com.letsgofishing.comparison;

import java.time.ZonedDateTime;

/// 満潮・干潮の 1 回の写し。conditions の満干と同じ概念で、上流から写すのは `adapter/out/conditions` だけ。
///
/// @param time 時刻（Asia/Tokyo）
/// @param tideCm 潮位（cm）。基準面は [DaySummary#tideDatum()]
public record TideEvent(ZonedDateTime time, double tideCm) {}
