package com.letsgofishing.comparison.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionField;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import com.letsgofishing.core.config.CoreConfig;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/// 比較画面の枠と一覧のエンドポイントの検査（spot-comparison 要件 1.6、2.1、2.7、2.8、2.9、6.1、10.2、11.1、11.4）。
/// 一覧の行・セルの中身は 5.4〜5.6 の検査で確かめる。
@WebMvcTest(ComparisonController.class)
@Import(CoreConfig.class)
class ComparisonControllerTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    static final List<LocalDate> COMPARABLE_DATES =
            List.of(TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3));

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    CompareSpotsUseCase compareSpots;

    @Test
    void 枠に比較できる4日と表示間隔と表示範囲の選択の操作を置き選んだ値に印を付ける() {
        given(compareSpots.resolveSelection(new SelectionInput("2026-12-24", "3h", "all")))
                .willReturn(selection(TODAY.plusDays(2), TimeInterval.EVERY_THREE_HOURS, TimeRange.ALL_DAY, Set.of()));

        String html = renderPage("/comparison?date=2026-12-24&interval=3h&range=all");

        assertThat(html)
                .contains("hx-get=\"/comparison/table\"")
                .contains("hx-trigger=\"change\"")
                .contains("hx-target=\"#comparison-table\"")
                .contains("hx-indicator=\"#comparison-table\"")
                .containsSubsequence(
                        "name=\"date\"",
                        "value=\"2026-12-22\"",
                        "12/22（火）",
                        "value=\"2026-12-23\"",
                        "12/23（水）",
                        "value=\"2026-12-24\"",
                        "checked",
                        "12/24（木）",
                        "value=\"2026-12-25\"",
                        "12/25（金）")
                .containsSubsequence("name=\"interval\"", "value=\"1h\"", "1 時間ごと", "value=\"3h\"", "checked")
                .containsSubsequence("3 時間ごと", "name=\"range\"", "value=\"all\"", "checked", "終日")
                .containsSubsequence("value=\"daytime\"", "日中")
                .doesNotContain("value=\"2026-12-26\"")
                .doesNotContain("value=\"2026-12-21\"");
    }

    @Test
    void 枠は解釈した選択で一覧を後から読み込む要素と読み込み中の表示を置き条件データを待たない() {
        given(compareSpots.resolveSelection(any()))
                .willReturn(selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()));

        String html = renderPage("/comparison");

        assertThat(html)
                .containsSubsequence(
                        "id=\"comparison-table\"",
                        "hx-get=\"/comparison/table?date=2026-12-23&amp;interval=1h&amp;range=daytime\"",
                        "hx-trigger=\"load\"",
                        "読み込み中",
                        "</div>");
        verify(compareSpots).resolveSelection(new SelectionInput(null, null, null));
        verify(compareSpots, never()).compare(any());
    }

    @Test
    void 枠は共通レイアウトでスコアが参考値であることとフッターの出典を出す() {
        given(compareSpots.resolveSelection(any()))
                .willReturn(selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()));

        String html = renderPage("/comparison");

        assertThat(html)
                .contains("<title>釣り場の比較 - LetsGoFishing</title>")
                .containsSubsequence("</header>", "<main", "釣り場の比較", "スコアは参考値です", "</main>", "<footer")
                .contains("© OpenStreetMap contributors")
                .contains("Weather data by Open-Meteo.com")
                .contains("出典：気象庁ホームページ（潮位表）を加工して作成")
                .contains("id=\"core-send-error\"")
                .doesNotContain("th:");
    }

    @Test
    void 不正な値でも200で既定値に置き換えたことと無効だった項目を告知する() {
        given(compareSpots.resolveSelection(new SelectionInput("2026-13-99", "2h", "night")))
                .willReturn(selection(
                        TODAY.plusDays(1),
                        TimeInterval.HOURLY,
                        TimeRange.DAYTIME,
                        Set.of(SelectionField.DATE, SelectionField.INTERVAL, SelectionField.RANGE)));

        String html = renderPage("/comparison?date=2026-13-99&interval=2h&range=night");

        assertThat(html)
                .containsSubsequence("role=\"status\"", "日付", "表示間隔", "表示範囲", "既定の値で表示しています")
                .contains("hx-get=\"/comparison/table?date=2026-12-23&amp;interval=1h&amp;range=daytime\"")
                .doesNotContain("2026-13-99")
                .doesNotContain("night");
    }

    @Test
    void 指定が有効なら無効の告知を出さない() {
        given(compareSpots.resolveSelection(any()))
                .willReturn(selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()));

        assertThat(renderPage("/comparison")).doesNotContain("既定の値で表示しています");
    }

    @Test
    void 一覧は解釈した選択で比較し部分HTMLと解釈した後の選択のHXReplaceUrlを返す() {
        Selection selection =
                selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of(SelectionField.INTERVAL));
        given(compareSpots.resolveSelection(new SelectionInput("2026-12-23", "bogus", null)))
                .willReturn(selection);
        given(compareSpots.compare(selection))
                .willReturn(new ComparisonTable(selection, List.of(), List.of(), 0, List.of()));

        MvcTestResult result = mvc.get()
                .uri("/comparison/table?date=2026-12-23&interval=bogus")
                .header("HX-Request", "true")
                .exchange();

        assertThat(result)
                .hasStatusOk()
                .hasViewName("comparison/fragments/table :: table")
                .hasHeader("HX-Replace-Url", "/comparison?date=2026-12-23&interval=1h&range=daytime");
        String html = body(result);
        assertThat(html).doesNotContain("<html").doesNotContain("<footer").doesNotContain("th:");
        verify(compareSpots).compare(selection);
    }

    @Test
    void 一覧の想定外の失敗はcoreのエラーの部分HTMLを500で返し一覧の要素に入れられる() {
        Selection selection = selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of());
        given(compareSpots.resolveSelection(any())).willReturn(selection);
        given(compareSpots.compare(selection)).willThrow(new IllegalStateException("DB down"));

        MvcTestResult result =
                mvc.get().uri("/comparison/table").header("HX-Request", "true").exchange();

        assertThat(result).hasStatus5xxServerError().hasViewName("fragments/error-panel");
        assertThat(body(result).strip())
                .startsWith("<div class=\"error-panel\"")
                .contains("処理できませんでした")
                .contains("data-core-reload")
                .doesNotContain("DB down");
    }

    @Test
    void 枠にも一覧にも釣り場を変える操作を置かない() {
        Selection selection = selection(TODAY.plusDays(1), TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of());
        given(compareSpots.resolveSelection(any())).willReturn(selection);
        given(compareSpots.compare(selection))
                .willReturn(new ComparisonTable(selection, List.of(), List.of(), 0, List.of()));

        String page = renderPage("/comparison");
        MvcTestResult result = mvc.get().uri("/comparison/table").exchange();
        assertThat(result).hasStatusOk();
        String table = body(result);

        for (String html : List.of(page, table)) {
            assertThat(html)
                    .doesNotContain("hx-post")
                    .doesNotContain("hx-put")
                    .doesNotContain("hx-delete")
                    .doesNotContain("hx-patch")
                    .doesNotContain("method=\"post\"")
                    .doesNotContain("/spots/new")
                    .doesNotContain("/edit")
                    .doesNotContain("comparison-target");
        }
    }

    @Test
    void 枠と一覧に更新の要求を受けない() {
        assertThat(mvc.post().uri("/comparison").exchange()).hasStatus(405);
        assertThat(mvc.post().uri("/comparison/table").exchange()).hasStatus(405);
    }

    private String renderPage(String path) {
        MvcTestResult result = mvc.get().uri(path).exchange();
        assertThat(result).hasStatusOk().hasViewName("comparison/page");
        return body(result);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static Selection selection(
            LocalDate date, TimeInterval interval, TimeRange range, Set<SelectionField> invalidFields) {
        return new Selection(date, interval, range, COMPARABLE_DATES, invalidFields);
    }
}
