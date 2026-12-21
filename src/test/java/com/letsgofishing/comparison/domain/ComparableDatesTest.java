package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/// 比較できる日付（今日〜3 日後の 4 日）と既定の日付（翌日）を確かめる（spot-comparison 要件 2.1、2.2）。
class ComparableDatesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @Test
    void 今日から3日後までの4日を昇順に持つ() {
        ComparableDates dates = ComparableDates.startingOn(TODAY);

        assertThat(dates.dates())
                .containsExactly(
                        LocalDate.of(2026, 12, 21),
                        LocalDate.of(2026, 12, 22),
                        LocalDate.of(2026, 12, 23),
                        LocalDate.of(2026, 12, 24));
    }

    @Test
    void 年をまたいでも4日を持つ() {
        ComparableDates dates = ComparableDates.startingOn(LocalDate.of(2026, 12, 30));

        assertThat(dates.dates())
                .containsExactly(
                        LocalDate.of(2026, 12, 30),
                        LocalDate.of(2026, 12, 31),
                        LocalDate.of(2027, 1, 1),
                        LocalDate.of(2027, 1, 2));
    }

    @Test
    void 既定の日付は翌日() {
        assertThat(ComparableDates.startingOn(TODAY).defaultDate()).isEqualTo(LocalDate.of(2026, 12, 22));
    }

    @Test
    void 今日と3日後は含み昨日と4日後は含まない() {
        ComparableDates dates = ComparableDates.startingOn(TODAY);

        assertThat(dates.contains(TODAY)).isTrue();
        assertThat(dates.contains(TODAY.plusDays(3))).isTrue();
        assertThat(dates.contains(TODAY.minusDays(1))).isFalse();
        assertThat(dates.contains(TODAY.plusDays(4))).isFalse();
    }
}
