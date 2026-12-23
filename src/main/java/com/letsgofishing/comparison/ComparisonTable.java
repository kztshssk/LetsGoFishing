package com.letsgofishing.comparison;

import java.time.ZonedDateTime;
import java.util.List;

/// 比較一覧。比較画面の釣り場（行）× 時間帯（列）の表と、その出典（spot-comparison design「比較一覧の型」）。
///
/// リストは変更できない形で持つ。比較対象の釣り場が 1 件もなければ `rows` は空。
///
/// @param selection 一覧を組み立てた選択
/// @param timeSlots 時間帯（列の時刻、Asia/Tokyo）。昇順
/// @param rows 釣り場ごとの行。比較対象の名前順で、表示上限まで
/// @param hiddenSpotCount 表示上限を超えたので表示していない釣り場の件数（spot-comparison 要件 1.4）。なければ 0
/// @param attributions 比較できた行の出典。最初に現れた順で、重複なし（spot-comparison 要件 10.1）
public record ComparisonTable(
        Selection selection,
        List<ZonedDateTime> timeSlots,
        List<SpotRow> rows,
        int hiddenSpotCount,
        List<Attribution> attributions) {

    public ComparisonTable {
        timeSlots = List.copyOf(timeSlots);
        rows = List.copyOf(rows);
        attributions = List.copyOf(attributions);
    }
}
