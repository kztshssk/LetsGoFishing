package com.letsgofishing.comparison;

import java.time.ZonedDateTime;

/// セル。1 つの釣り場の 1 つの時間帯の条件と参考スコア。
///
/// @param time 時間帯の時刻（Asia/Tokyo）
/// @param conditions セルの条件
/// @param score 参考スコア
/// @param best 行の中で、表示している時間帯のうちスコアが最も高い時間帯なら true。同点はすべて true（spot-comparison 要件 6.6）。
///     算出不可のセルは常に false
public record Cell(ZonedDateTime time, CellConditions conditions, ReferenceScore score, boolean best) {}
