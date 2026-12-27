package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionField;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/// URL の選択の解釈と、無効な値の既定値への置き換えを確かめる。
///
/// 根拠: spot-comparison 要件 2.1、2.2、2.8、2.9
class SelectionResolverTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate TOMORROW = LocalDate.of(2026, 12, 22);

    @Test
    void 指定がなければ翌日と1時間ごとと日中にし無効の項目は空() {
        Selection selection = SelectionResolver.resolve(new SelectionInput(null, null, null), TODAY);

        assertThat(selection.date()).isEqualTo(TOMORROW);
        assertThat(selection.interval()).isEqualTo(TimeInterval.HOURLY);
        assertThat(selection.range()).isEqualTo(TimeRange.DAYTIME);
        assertThat(selection.invalidFields()).isEmpty();
    }

    @Test
    void 空の指定は指定なしと同じく既定値にし無効の項目は空() {
        Selection selection = SelectionResolver.resolve(new SelectionInput("", "", ""), TODAY);

        assertThat(selection.date()).isEqualTo(TOMORROW);
        assertThat(selection.interval()).isEqualTo(TimeInterval.HOURLY);
        assertThat(selection.range()).isEqualTo(TimeRange.DAYTIME);
        assertThat(selection.invalidFields()).isEmpty();
    }

    @Test
    void 比較できる日付の4日を持つ() {
        Selection selection = SelectionResolver.resolve(new SelectionInput(null, null, null), TODAY);

        assertThat(selection.comparableDates())
                .containsExactlyElementsOf(ComparableDates.startingOn(TODAY).dates());
    }

    @Test
    void 有効な指定はそのまま使う() {
        Selection selection = SelectionResolver.resolve(new SelectionInput("2026-12-24", "3h", "all"), TODAY);

        assertThat(selection.date()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(selection.interval()).isEqualTo(TimeInterval.EVERY_THREE_HOURS);
        assertThat(selection.range()).isEqualTo(TimeRange.ALL_DAY);
        assertThat(selection.invalidFields()).isEmpty();
    }

    @Test
    void 今日を指定できる() {
        Selection selection = SelectionResolver.resolve(new SelectionInput("2026-12-21", "1h", "daytime"), TODAY);

        assertThat(selection.date()).isEqualTo(TODAY);
        assertThat(selection.invalidFields()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-20", "2026-12-25", "tomorrow", "2026/12/22", "2026-13-01", " "})
    void 範囲外や読めない日付は翌日にして日付を無効にする(String date) {
        Selection selection = SelectionResolver.resolve(new SelectionInput(date, "3h", "all"), TODAY);

        assertThat(selection.date()).isEqualTo(TOMORROW);
        assertThat(selection.interval()).isEqualTo(TimeInterval.EVERY_THREE_HOURS);
        assertThat(selection.range()).isEqualTo(TimeRange.ALL_DAY);
        assertThat(selection.invalidFields()).containsExactly(SelectionField.DATE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1H", "2h", "hourly", "HOURLY"})
    void 未知の表示間隔は1時間ごとにして表示間隔を無効にする(String interval) {
        Selection selection = SelectionResolver.resolve(new SelectionInput("2026-12-23", interval, "all"), TODAY);

        assertThat(selection.date()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(selection.interval()).isEqualTo(TimeInterval.HOURLY);
        assertThat(selection.range()).isEqualTo(TimeRange.ALL_DAY);
        assertThat(selection.invalidFields()).containsExactly(SelectionField.INTERVAL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALL", "Daytime", "night", "ALL_DAY"})
    void 未知の表示範囲は日中にして表示範囲を無効にする(String range) {
        Selection selection = SelectionResolver.resolve(new SelectionInput("2026-12-23", "3h", range), TODAY);

        assertThat(selection.date()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(selection.interval()).isEqualTo(TimeInterval.EVERY_THREE_HOURS);
        assertThat(selection.range()).isEqualTo(TimeRange.DAYTIME);
        assertThat(selection.invalidFields()).containsExactly(SelectionField.RANGE);
    }

    @Test
    void すべて無効なら3項目を順に入れる() {
        Selection selection = SelectionResolver.resolve(new SelectionInput("2026-12-25", "1H", "x"), TODAY);

        assertThat(selection.date()).isEqualTo(TOMORROW);
        assertThat(selection.interval()).isEqualTo(TimeInterval.HOURLY);
        assertThat(selection.range()).isEqualTo(TimeRange.DAYTIME);
        assertThat(selection.invalidFields())
                .containsExactly(SelectionField.DATE, SelectionField.INTERVAL, SelectionField.RANGE);
    }
}
