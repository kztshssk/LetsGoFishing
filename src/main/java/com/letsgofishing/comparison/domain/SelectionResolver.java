package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionField;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/// URL の選択の解釈。読めない値と比較できる日付の外の日付を既定値に置き換え、置き換えた項目を
/// [Selection#invalidFields()] に入れる（spot-comparison 要件 2.1、2.2、2.8、2.9）。
///
/// - 指定がない（`null`・空）項目は既定値にし、無効にしない。指定がないのは誤りではないため。空白だけの値は読めない値として無効にする
/// - 既定値は、日付が翌日、表示間隔が [TimeInterval#HOURLY]、表示範囲が [TimeRange#DAYTIME]
/// - 日付は ISO の形（`2026-12-21`）だけを読む。表示間隔と表示範囲は `id` と完全に一致したときだけ読み、大文字・小文字を区別する。
///   URL の値は利用者のブックマークに残る外部の契約なので、似た綴りを受け入れて契約を広げない
public final class SelectionResolver {

    private static final TimeInterval DEFAULT_INTERVAL = TimeInterval.HOURLY;
    private static final TimeRange DEFAULT_RANGE = TimeRange.DAYTIME;

    private SelectionResolver() {}

    /// URL の選択を解釈する。例外にはせず、無効な項目は既定値に置き換える。
    ///
    /// @param today 今日（Asia/Tokyo の暦日）。ユースケースが `Clock` から求めて渡す
    public static Selection resolve(SelectionInput input, LocalDate today) {
        ComparableDates comparableDates = ComparableDates.startingOn(today);
        Set<SelectionField> invalidFields = EnumSet.noneOf(SelectionField.class);

        LocalDate date = comparableDates.defaultDate();
        String rawDate = input.date();
        if (rawDate != null && isSpecified(rawDate)) {
            Optional<LocalDate> parsed = parseDate(rawDate).filter(comparableDates::contains);
            if (parsed.isPresent()) {
                date = parsed.get();
            } else {
                invalidFields.add(SelectionField.DATE);
            }
        }

        TimeInterval interval = resolveById(
                input.interval(),
                TimeInterval.values(),
                TimeInterval::id,
                DEFAULT_INTERVAL,
                SelectionField.INTERVAL,
                invalidFields);
        TimeRange range = resolveById(
                input.range(), TimeRange.values(), TimeRange::id, DEFAULT_RANGE, SelectionField.RANGE, invalidFields);

        return new Selection(date, interval, range, comparableDates.dates(), invalidFields);
    }

    private static boolean isSpecified(@Nullable String value) {
        return value != null && !value.isEmpty();
    }

    private static Optional<LocalDate> parseDate(String value) {
        try {
            return Optional.of(LocalDate.parse(value));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static <E extends Enum<E>> E resolveById(
            @Nullable String value,
            E[] candidates,
            Function<E, String> id,
            E defaultValue,
            SelectionField field,
            Set<SelectionField> invalidFields) {
        if (!isSpecified(value)) {
            return defaultValue;
        }
        Optional<E> matched = Arrays.stream(candidates)
                .filter(candidate -> id.apply(candidate).equals(value))
                .findFirst();
        if (matched.isEmpty()) {
            invalidFields.add(field);
        }
        return matched.orElse(defaultValue);
    }
}
