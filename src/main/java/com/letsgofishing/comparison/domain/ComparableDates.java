package com.letsgofishing.comparison.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/// 比較できる日付。今日（Asia/Tokyo）から 3 日後までの 4 日で、比較画面で 1 度に 1 日を選ぶ（spot-comparison 要件 2.1、2.2）。
///
/// 今日は引数で受け取る。ユースケースが `Clock`（Asia/Tokyo）から求めて渡す（spot-comparison design「SelectionResolver・ComparableDates」）。
/// 4 日は conditions が受け付ける期間（今日〜3 日後）と同じなので、条件データは 4 日分を 1 回で要求できる。
public final class ComparableDates {

    /// 今日から何日後までを比較できる日付にするか。
    static final int DAYS_AHEAD = 3;

    private final List<LocalDate> dates;

    private ComparableDates(LocalDate today) {
        this.dates = Stream.iterate(today, date -> date.plusDays(1))
                .limit(DAYS_AHEAD + 1L)
                .toList();
    }

    /// 今日から始まる比較できる日付を作る。
    ///
    /// @param today 今日（Asia/Tokyo の暦日）
    public static ComparableDates startingOn(LocalDate today) {
        return new ComparableDates(Objects.requireNonNull(today, "today must not be null"));
    }

    /// 比較できる日付。今日から 3 日後までの 4 日、昇順。変更できない。
    public List<LocalDate> dates() {
        return dates;
    }

    /// 既定の日付。日付を指定しないで比較画面を開いたときと、指定が無効だったときに表示する翌日（spot-comparison 要件 2.2、2.9）。
    public LocalDate defaultDate() {
        return dates.get(1);
    }

    /// 比較できる日付に含むか。今日と 3 日後を含む。
    public boolean contains(LocalDate date) {
        return dates.contains(date);
    }
}
