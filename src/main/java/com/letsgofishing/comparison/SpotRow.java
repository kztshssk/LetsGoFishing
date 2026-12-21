package com.letsgofishing.comparison;

import java.util.List;

/// 比較一覧の 1 釣り場の行。条件データを比較できた行か、取得できなかった行のどちらか。
public sealed interface SpotRow {

    /// 釣り場の名前。
    String spotName();

    /// 釣り場の種別。
    SpotType spotType();

    /// 条件データを比較できた行。リストは変更できない形で持つ。
    ///
    /// @param spotName 釣り場の名前
    /// @param spotType 釣り場の種別
    /// @param day 選んだ日付の日別の要約
    /// @param cells セル。[ComparisonTable#timeSlots()] と同じ並び
    /// @param notices 行の警告。遠方の予報地点 → 欠けているデータ（気象・波の順）→ 潮汐データなし → 潮位の代替 → 古いデータ（気象・波・潮汐の順）
    record Compared(String spotName, SpotType spotType, DaySummary day, List<Cell> cells, List<RowNotice> notices)
            implements SpotRow {

        public Compared {
            cells = List.copyOf(cells);
            notices = List.copyOf(notices);
        }
    }

    /// 条件データを取得できなかった行（spot-comparison 要件 7.4）。他の行は通常どおり比較する。
    ///
    /// @param spotName 釣り場の名前
    /// @param spotType 釣り場の種別
    record Unavailable(String spotName, SpotType spotType) implements SpotRow {}
}
