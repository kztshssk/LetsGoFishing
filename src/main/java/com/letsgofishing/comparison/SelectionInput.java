package com.letsgofishing.comparison;

import org.jspecify.annotations.Nullable;

/// URL のクエリで指定された選択。解釈する前の文字列のまま持つ（spot-comparison design「サービスのインターフェース」）。
///
/// @param date 日付（ISO の形、例: `2026-12-21`）。指定がなければ null または空（既定値にし、無効にしない）
/// @param interval 表示間隔（[TimeInterval#id()]）。指定がなければ null または空（既定値にし、無効にしない）
/// @param range 表示範囲（[TimeRange#id()]）。指定がなければ null または空（既定値にし、無効にしない）
public record SelectionInput(
        @Nullable String date,
        @Nullable String interval,
        @Nullable String range) {}
