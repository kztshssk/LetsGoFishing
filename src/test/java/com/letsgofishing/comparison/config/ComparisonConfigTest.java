package com.letsgofishing.comparison.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.application.ConditionsSource;
import com.letsgofishing.comparison.application.ConditionsSource.ConditionsLookup;
import com.letsgofishing.comparison.application.SpotSource;
import com.letsgofishing.core.AppTime;
import com.letsgofishing.core.web.NavigationItem;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/// 比較のユースケースの組み立て（spot-comparison 要件 9.3、11.2、design「ファイル構成の計画」の `ComparisonConfig`）。
/// 出力 port はフェイクに、時計は固定に差し替える。DB は使わない。
class ComparisonConfigTest {

    /// 2026-12-21 12:00（Asia/Tokyo）。
    private static final Clock FIXED = Clock.fixed(Instant.parse("2026-12-21T03:00:00Z"), AppTime.ZONE);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ComparisonConfig.class)
            .withBean(SpotSource.class, () -> List::of)
            .withBean(ConditionsSource.class, () -> (location, code, start, end) -> new ConditionsLookup.Unavailable())
            .withBean(Clock.class, () -> FIXED);

    @Test
    void application_ymlの既定値と出力portと時計でユースケースが組み立てられる() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer()).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CompareSpotsUseCase.class);
            CompareSpotsUseCase useCase = context.getBean(CompareSpotsUseCase.class);

            // 今日は注入した時計から求め、既定の日付は翌日になる
            Selection selection = useCase.resolveSelection(new SelectionInput(null, null, null));
            assertThat(selection.date()).isEqualTo(LocalDate.of(2026, 12, 22));

            // 表示の設定（日中の開始 05:00）が渡っている。比較対象は出力 port から受け取る（0 件）
            ComparisonTable table = useCase.compare(selection);
            assertThat(table.rows()).isEmpty();
            assertThat(table.timeSlots()).isNotEmpty();
            assertThat(table.timeSlots().getFirst().toLocalTime()).isEqualTo(LocalTime.of(5, 0));
        });
    }

    @Test
    void 共通レイアウトのナビゲーションに比較画面を順20で登録する() {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> assertThat(
                                context.getBeansOfType(NavigationItem.class).values())
                        .containsExactly(new NavigationItem("比較", "/comparison", 20)));
    }

    @Test
    void 設定がなければ起動に失敗する() {
        runner.run(context -> assertThat(context).hasFailed());
    }
}
