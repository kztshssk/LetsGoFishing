package com.letsgofishing.comparison;

import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/// 解釈した選択。比較画面に表示する日付・表示間隔・表示範囲と、選べる日付、既定値に置き換えた項目を持つ。
///
/// リストと集合は変更できない形で持つ。無効だった項目は [SelectionField] の順に並ぶ。
///
/// @param date 比較する日付（Asia/Tokyo）
/// @param interval 表示間隔
/// @param range 表示範囲
/// @param comparableDates 比較できる日付。今日（Asia/Tokyo）から 3 日後までの 4 日、昇順
/// @param invalidFields 指定が無効だったので既定値に置き換えた項目。なければ空
public record Selection(
        LocalDate date,
        TimeInterval interval,
        TimeRange range,
        List<LocalDate> comparableDates,
        Set<SelectionField> invalidFields) {

    public Selection {
        comparableDates = List.copyOf(comparableDates);
        invalidFields = invalidFields.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(invalidFields));
    }
}
