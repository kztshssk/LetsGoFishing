package com.letsgofishing.comparison.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.Cell;
import com.letsgofishing.comparison.CellConditions;
import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.CompassPoint;
import com.letsgofishing.comparison.DataKind;
import com.letsgofishing.comparison.DaySummary;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.Judgement;
import com.letsgofishing.comparison.ReferenceScore;
import com.letsgofishing.comparison.RowNotice;
import com.letsgofishing.comparison.ScoreBasis;
import com.letsgofishing.comparison.ScoringItem;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionField;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.SpotRow;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TideMovement;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.core.config.CoreConfig;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/// 比較画面の枠と一覧とセルの詳細の検査（spot-comparison 要件 1.2〜1.4、1.6、2.1、2.7〜2.9、3.1〜3.7、4.1〜4.6、6.1〜6.6、
/// 7.2〜7.4、8.1〜8.4、10.1、10.2、11.1、11.4）。
@WebMvcTest(ComparisonController.class)
@Import(CoreConfig.class)
class ComparisonControllerTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 22);
    static final List<LocalDate> COMPARABLE_DATES =
            List.of(TODAY, TODAY.plusDays(1), TODAY.plusDays(2), TODAY.plusDays(3));
    static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    static final LocalDate DAY = TODAY.plusDays(1);

    /// セルの詳細（Popover）の要素の印。
    static final String DETAIL_MARKER = "class=\"cell-detail\"";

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

    @Test
    void 枠の一覧の要素は差し替えのたびに全体を読み上げず状態の行だけを読み上げる() {
        given(compareSpots.resolveSelection(any()))
                .willReturn(selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()));

        String html = renderPage("/comparison");

        assertThat(html)
                .containsSubsequence("id=\"comparison-status\"", "role=\"status\"", "id=\"comparison-table\"")
                .doesNotContain("aria-live");
    }

    @Test
    void 枠の無効の告知は選択の操作で一覧を読み込み直すときに消す() {
        given(compareSpots.resolveSelection(any()))
                .willReturn(selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of(SelectionField.DATE)));

        String html = renderPage("/comparison?date=bogus");

        assertThat(html)
                .containsSubsequence("id=\"comparison-page-notice\"", "既定の値で表示しています", "<form")
                .contains("hx-on::before-request=\"document.getElementById('comparison-page-notice')"
                        + ".replaceChildren()\"");
    }

    @Test
    void 一覧は状態の行を枠の状態の行へ差し込み日付と件数を知らせる() {
        String html = renderTable(table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())), 0));

        assertThat(html)
                .containsSubsequence(
                        "id=\"comparison-status\"", "hx-swap-oob=\"innerHTML\"", "12/23（水）の一覧を表示しました（釣り場 1 件）");
    }

    @Test
    void 行の見出しに釣り場の名前と種別を出す() {
        String html = renderTable(table(
                List.of(
                        comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of()),
                        comparedRow("大磯港", SpotType.BREAKWATER, tideTableDay(), List.of()),
                        new SpotRow.Unavailable("鵠沼海岸", SpotType.SURF)),
                0));

        assertThat(html)
                .containsSubsequence(
                        "<table",
                        "<th scope=\"row\"",
                        "城ヶ島",
                        "磯",
                        "<th scope=\"row\"",
                        "大磯港",
                        "堤防",
                        "<th scope=\"row\"",
                        "鵠沼海岸",
                        "サーフ",
                        "</table>")
                .containsSubsequence("<th scope=\"col\"", "06:00", "<th scope=\"col\"", "09:00")
                .doesNotContain("BREAKWATER")
                .doesNotContain("比較対象の釣り場がありません");
    }

    @Test
    void 比較対象が0件なら一覧の代わりに案内と釣り場一覧へのリンクを出す() {
        String html = renderTable(table(List.of(), 0));

        assertThat(html)
                .containsSubsequence("比較対象の釣り場がありません", "href=\"/spots\"")
                .doesNotContain("<table");
    }

    @Test
    void 表示上限を超えた釣り場があれば表示していない件数と表示上限を出す() {
        String html = renderTable(table(
                List.of(
                        comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of()),
                        comparedRow("大磯港", SpotType.BREAKWATER, tideTableDay(), List.of())),
                3));

        assertThat(html).contains("ほかに 3 件の比較対象があります（表示上限 2 件）");
    }

    @Test
    void 表示していない釣り場がなければ件数を出さない() {
        String html = renderTable(table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())), 0));

        assertThat(html).doesNotContain("ほかに");
    }

    @Test
    void 一覧の要求でも無効だった項目があれば一覧に告知を出す() {
        Selection selection = selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of(SelectionField.DATE));
        given(compareSpots.resolveSelection(any())).willReturn(selection);
        given(compareSpots.compare(selection))
                .willReturn(new ComparisonTable(selection, timeSlots(), List.of(), 0, List.of()));

        String html = body(mvc.get().uri("/comparison/table?date=2026-12-21").exchange());

        assertThat(html).containsSubsequence("role=\"status\"", "日付", "既定の値で表示しています");
    }

    @Test
    void 行の見出しに日の出と日の入りと潮回りと満潮干潮の時刻を基準面とともに出す() {
        String html = renderTable(table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())), 0));

        assertThat(html)
                .containsSubsequence("日の出", "06:48", "日の入り", "16:35")
                .containsSubsequence("潮回り", "大潮")
                .containsSubsequence("満潮", "05:12", "152 cm", "17:40", "160 cm")
                .containsSubsequence("干潮", "11:20", "20 cm")
                .containsSubsequence("潮位の基準面", "潮位表基準面")
                .doesNotContain("推定")
                .doesNotContain("平均海面")
                .doesNotContain("データなし");
    }

    @Test
    void 日の出と日の入りの値がなければ横棒を出す() {
        DaySummary day =
                new DaySummary(null, null, TidePhase.KOSHIO, TideDatum.TIDE_TABLE_DATUM, List.of(), List.of(), false);

        String html = renderTable(table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, day, List.of())), 0));

        assertThat(html).containsSubsequence("日の出", "—", "日の入り", "—").containsSubsequence("潮回り", "小潮");
    }

    @Test
    void 代替の潮位なら平均海面と推定と代替の理由を出す() {
        DaySummary day = new DaySummary(
                at(6, 48),
                at(16, 35),
                TidePhase.NAKASHIO,
                TideDatum.MEAN_SEA_LEVEL,
                List.of(new TideEvent(at(5, 30), 48.6)),
                List.of(new TideEvent(at(11, 50), -52.4)),
                true);

        String html = renderTable(table(
                List.of(comparedRow(
                        "城ヶ島",
                        SpotType.ROCKY,
                        day,
                        List.of(new RowNotice.TideFallback(SourceProblem.NO_STATION_NEARBY)))),
                0));

        assertThat(html)
                .containsSubsequence("潮回り", "中潮")
                .containsSubsequence("満潮", "05:30", "49 cm", "推定")
                .containsSubsequence("干潮", "11:50", "-52 cm", "推定")
                .containsSubsequence("潮位の基準面", "平均海面")
                .containsSubsequence("潮位は代替値（平均海面基準）", "近くに観測地点がない");
    }

    @Test
    void 代替の理由がなければ代替であることだけを出す() {
        String html = renderTable(table(
                List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of(new RowNotice.TideFallback(null)))),
                0));

        assertThat(html).contains("潮位は代替値（平均海面基準）").doesNotContain("理由");
    }

    @Test
    void 潮汐データがなければ満潮干潮にデータなしと出し基準面を出さない() {
        DaySummary day = new DaySummary(at(6, 48), at(16, 35), TidePhase.WAKASHIO, null, List.of(), List.of(), false);

        String html = renderTable(
                table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, day, List.of(new RowNotice.NoTideData()))), 0));

        assertThat(html)
                .containsSubsequence("満潮", "データなし", "干潮", "データなし")
                .contains("潮汐のデータがありません")
                .doesNotContain("潮位の基準面");
    }

    @Test
    void 行の警告に遠方の予報地点の距離と欠けているデータと古いデータの取得時刻を順に出す() {
        String html = renderTable(table(
                List.of(comparedRow(
                        "城ヶ島",
                        SpotType.ROCKY,
                        tideTableDay(),
                        List.of(
                                new RowNotice.FarForecastPoint(23.44),
                                new RowNotice.MissingData(DataKind.WEATHER),
                                new RowNotice.MissingData(DataKind.WAVES),
                                new RowNotice.StaleData(
                                        DataKind.TIDE, ZonedDateTime.of(TODAY, LocalTime.of(9, 5), TOKYO))))),
                0));

        assertThat(html)
                .containsSubsequence(
                        "波の値は沖合の状況を表します", "23.4 km", "気象のデータが欠けています", "波のデータが欠けています", "潮汐は古いデータです", "12/22 09:05");
    }

    @Test
    void 取得できなかった行は名前と種別と取得できなかったことだけを出し他の行は通常どおり出す() {
        String html = renderTable(table(
                List.of(
                        new SpotRow.Unavailable("鵠沼海岸", SpotType.SURF),
                        comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())),
                0));

        assertThat(html).containsSubsequence("鵠沼海岸", "サーフ", "colspan=\"2\"", "条件データを取得できませんでした", "城ヶ島", "日の出", "06:48");
        String unavailableRow = html.substring(html.indexOf("鵠沼海岸"), html.indexOf("城ヶ島"));
        assertThat(unavailableRow).doesNotContain("日の出").doesNotContain("潮回り").doesNotContain("満潮");
    }

    @Test
    void 一覧の下に出典の表示文とリンクとライセンスを出す() {
        ComparisonTable table = new ComparisonTable(
                selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()),
                timeSlots(),
                List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())),
                0,
                List.of(
                        new Attribution(
                                "Weather data by Open-Meteo.com", URI.create("https://open-meteo.com/"), "CC BY 4.0"),
                        new Attribution(
                                "出典：気象庁ホームページ（潮位表）を加工して作成",
                                URI.create("https://www.data.jma.go.jp/kaiyou/db/tide/suisan/"),
                                null)));

        String html = renderTable(table);

        assertThat(html)
                .containsSubsequence(
                        "</table>",
                        "データの出典",
                        "href=\"https://open-meteo.com/\"",
                        "Weather data by Open-Meteo.com",
                        "ライセンス: CC BY 4.0",
                        "href=\"https://www.data.jma.go.jp/kaiyou/db/tide/suisan/\"",
                        "出典：気象庁ホームページ（潮位表）を加工して作成")
                .containsOnlyOnce("ライセンス:");
    }

    @Test
    void 出典がなければ出典の見出しを出さない() {
        assertThat(renderTable(table(List.of(new SpotRow.Unavailable("鵠沼海岸", SpotType.SURF)), 0)))
                .doesNotContain("データの出典");
    }

    @Test
    void 潮位のグラフを描かない() {
        String html = renderTable(table(List.of(comparedRow("城ヶ島", SpotType.ROCKY, tideTableDay(), List.of())), 0));

        assertThat(html).doesNotContain("<canvas").doesNotContain("<svg");
    }

    @Test
    void セルに風速と16方位と風向の関係と最大瞬間風速と天気と降水量と有義波高と潮位の動きを出す() {
        Cell cell = cell(
                at(6, 0),
                values(at(6, 0), 3.24, 22.5, 5.04, 0.5, 61, 1.2),
                CompassPoint.NNE,
                WindRelation.TAILWIND,
                TideMovement.RISING,
                scored(72, false, List.of()),
                false);

        String html = cellHtml(renderTable(tableWithCells(tideTableDay(), cell)), 0);

        assertThat(html)
                .containsSubsequence(
                        "風", "3.2 m/s", "北北東", "追い風", "最大瞬間", "5.0 m/s", "天気", "小雨", "降水", "0.5 mm", "波高", "1.2 m", "潮",
                        "上げ")
                .doesNotContain("NNE")
                .doesNotContain("TAILWIND")
                .doesNotContain("RISING");
    }

    @Test
    void 列挙の値をそれぞれの表示名で出す() {
        Cell headwind = cell(
                at(6, 0),
                values(at(6, 0), 8.0, 180.0, 10.0, 0.0, 3, 2.0),
                CompassPoint.S,
                WindRelation.HEADWIND,
                TideMovement.NEAR_HIGH,
                scored(30, false, List.of()),
                false);
        Cell crosswind = cell(
                at(9, 0),
                values(at(9, 0), 4.0, 270.0, 6.0, 0.0, 45, 1.0),
                CompassPoint.W,
                WindRelation.CROSSWIND,
                TideMovement.NEAR_LOW,
                scored(50, false, List.of()),
                false);

        String html = renderTable(tableWithCells(tideTableDay(), headwind, crosswind));

        assertThat(cellHtml(html, 0))
                .contains("南")
                .contains("向かい風")
                .contains("曇り")
                .contains("満潮付近");
        assertThat(cellHtml(html, 1)).contains("西").contains("横風").contains("霧").contains("干潮付近");
    }

    @Test
    void 天気コードに表示名がなければコードの数値を出す() {
        Cell cell = cell(
                at(6, 0),
                values(at(6, 0), 3.0, 0.0, 4.0, 0.0, 4, 1.0),
                CompassPoint.N,
                WindRelation.CROSSWIND,
                TideMovement.FALLING,
                scored(60, false, List.of()),
                false);

        String html = cellHtml(renderTable(tableWithCells(tideTableDay(), cell)), 0);

        assertThat(html).containsSubsequence("天気", "4", "降水").contains("下げ").doesNotContain("??");
    }

    @Test
    void 値なしの条件は横棒で出し0として出さない() {
        Cell cell = cell(
                at(6, 0),
                new HourlyValues(at(6, 0), null, null, null, null, null, null, null, null, null, null, null, null),
                null,
                null,
                null,
                new ReferenceScore.NotScorable(),
                false);

        String html = cellHtml(renderTable(tableWithCells(tideTableDay(), cell)), 0);

        assertThat(html)
                .containsSubsequence("風", "—", "最大瞬間", "—", "天気", "—", "降水", "—", "波高", "—", "潮", "—")
                .doesNotContain("0.0")
                .doesNotContain("m/s")
                .doesNotContain("データなし");
    }

    @Test
    void 風向があり風向の関係がなければ16方位だけを出す() {
        Cell cell = cell(
                at(6, 0),
                values(at(6, 0), 3.0, 90.0, 4.0, 0.0, 0, 1.0),
                CompassPoint.E,
                null,
                TideMovement.RISING,
                scored(60, false, List.of()),
                false);

        String html = cellHtml(renderTable(tableWithCells(tideTableDay(), cell)), 0);

        assertThat(html).contains("東").doesNotContain("風）").doesNotContain("（）");
    }

    @Test
    void 潮汐データがなければセルの潮位の動きにデータなしと出す() {
        DaySummary day = new DaySummary(at(6, 48), at(16, 35), TidePhase.WAKASHIO, null, List.of(), List.of(), false);
        Cell cell = cell(
                at(6, 0),
                values(at(6, 0), 3.0, 0.0, 4.0, 0.0, 0, 1.0),
                CompassPoint.N,
                WindRelation.CROSSWIND,
                null,
                scored(60, true, List.of()),
                false);

        String html = cellHtml(renderTable(tableWithCells(day, cell)), 0);

        assertThat(html).containsSubsequence("潮", "データなし");
    }

    @Test
    void スコアの数値を色の区分とともに出す() {
        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(6, 0), scored(70, false, List.of()), false),
                scoredCell(at(9, 0), scored(69, false, List.of()), false),
                scoredCell(at(12, 0), scored(40, false, List.of()), false),
                scoredCell(at(15, 0), scored(39, false, List.of()), false)));

        assertThat(cellHtml(html, 0)).containsSubsequence("score-band-high", ">70<");
        assertThat(cellHtml(html, 1)).containsSubsequence("score-band-mid", ">69<");
        assertThat(cellHtml(html, 2)).containsSubsequence("score-band-mid", ">40<");
        assertThat(cellHtml(html, 3)).containsSubsequence("score-band-low", ">39<");
    }

    @Test
    void 算出不可ならスコアの代わりに算出不可と出し色の区分を付けない() {
        String html = cellHtml(
                renderTable(
                        tableWithCells(tideTableDay(), scoredCell(at(6, 0), new ReferenceScore.NotScorable(), false))),
                0);

        assertThat(html)
                .contains("算出不可")
                .doesNotContain("score-band-")
                .doesNotContain("加点")
                .doesNotContain("減点");
    }

    @Test
    void データなしの項目があるスコアに欠けの印を付ける() {
        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(6, 0), scored(55, true, List.of()), false),
                scoredCell(at(9, 0), scored(55, false, List.of()), false)));

        assertThat(cellHtml(html, 0)).containsSubsequence(">55<", "一部のデータが欠けています");
        assertThat(cellHtml(html, 1)).doesNotContain("一部のデータが欠けています");
    }

    @Test
    void 最も高い時間帯に強調のクラスと最高の文字を付ける() {
        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(6, 0), scored(80, false, List.of()), true),
                scoredCell(at(9, 0), scored(60, false, List.of()), false)));

        assertThat(cellHtml(html, 0)).contains("comparison-cell-best").contains("最高");
        assertThat(cellHtml(html, 1)).doesNotContain("comparison-cell-best").doesNotContain("最高");
    }

    @Test
    void 加点と減点が最も大きい項目の名前を出す() {
        List<ScoreBasis> bases = List.of(
                new ScoreBasis(ScoringItem.WIND_SPEED, 10, new Judgement.WindSpeed(2.0)),
                new ScoreBasis(
                        ScoringItem.WIND_DIRECTION,
                        -5,
                        new Judgement.WindDirection(WindRelation.HEADWIND, 2.0, SpotType.ROCKY, false)),
                new ScoreBasis(ScoringItem.WAVE_HEIGHT, -15, new Judgement.WaveHeight(1.8, SpotType.ROCKY, false)),
                new ScoreBasis(ScoringItem.PRECIPITATION, 0, new Judgement.Precipitation(0.0)),
                new ScoreBasis(ScoringItem.MOVING_TIDE, 10, new Judgement.MovingTide(null, true, false)),
                new ScoreBasis(ScoringItem.TIDE_PHASE, 5, new Judgement.TidePhaseOfDay(TidePhase.OOSHIO)),
                new ScoreBasis(ScoringItem.MAZUME, 0, new Judgement.Mazume(null, null, false, false)));

        String html = cellHtml(
                renderTable(tableWithCells(tideTableDay(), scoredCell(at(6, 0), scored(55, false, bases), false))), 0);

        assertThat(html)
                .containsSubsequence("加点", "風速", "減点", "有義波高")
                .doesNotContain("潮が動く時間帯")
                .doesNotContain("潮回り");
    }

    @Test
    void 加点も減点もなければ項目名を出さない() {
        List<ScoreBasis> bases = List.of(new ScoreBasis(ScoringItem.WIND_SPEED, 0, new Judgement.NoData()));

        String html = cellHtml(
                renderTable(tableWithCells(tideTableDay(), scoredCell(at(6, 0), scored(50, true, bases), false))), 0);

        assertThat(html).doesNotContain("加点").doesNotContain("減点");
    }

    @Test
    void セル全体を詳細を開くボタンにし行と列ごとの詳細のPopoverを置く() {
        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(6, 0), scored(60, false, basesWithPoints(10, 0, 0, 0, 0, 0, 0)), false),
                scoredCell(at(9, 0), scored(60, false, basesWithPoints(10, 0, 0, 0, 0, 0, 0)), false)));

        assertThat(cellHtml(html, 1))
                .containsSubsequence(
                        "<button type=\"button\"",
                        "popovertarget=\"detail-0-1\"",
                        "class=\"cell-summary\"",
                        ">60<",
                        "</button>");
        assertThat(detailHtml(html, 1))
                .containsSubsequence(
                        "id=\"detail-0-1\"",
                        "popover",
                        "role=\"dialog\"",
                        "aria-labelledby=\"detail-0-1-title\"",
                        "id=\"detail-0-1-title\"",
                        "城ヶ島 12/23 09:00 の詳細",
                        "popovertarget=\"detail-0-1\"",
                        "popovertargetaction=\"hide\"",
                        "閉じる");
        assertThat(detailHtml(html, 0)).contains("id=\"detail-0-0\"").contains("城ヶ島 12/23 06:00 の詳細");
    }

    @Test
    void 詳細にうねりと波の周期と波向と潮位を基準面とともに含む全条件値を出す() {
        Cell cell = cell(
                at(6, 0),
                values(at(6, 0), 3.24, 90.0, 5.04, 0.5, 61, 1.2),
                CompassPoint.E,
                WindRelation.TAILWIND,
                TideMovement.RISING,
                scored(72, false, basesWithPoints(15, 5, 0, 0, 0, 0, 2)),
                false);

        String detail = detailHtml(renderTable(tableWithCells(tideTableDay(), cell)), 0);

        assertThat(detail)
                .containsSubsequence(
                        "風速",
                        "3.2 m/s",
                        "風向",
                        "東（90°）",
                        "追い風",
                        "最大瞬間風速",
                        "5.0 m/s",
                        "天気",
                        "小雨",
                        "降水量",
                        "0.5 mm",
                        "有義波高",
                        "1.2 m",
                        "波の周期",
                        "7.0 s",
                        "波向",
                        "90°",
                        "うねりの波高",
                        "0.8 m",
                        "うねりの周期",
                        "10.0 s",
                        "うねりの波向",
                        "120°",
                        "潮位",
                        "120 cm（潮位表基準面）",
                        "潮位の動き",
                        "上げ");
    }

    @Test
    void 詳細の値なしの条件は横棒で出し潮汐データがなければ潮位にデータなしと出す() {
        Cell missing = cell(
                at(6, 0),
                new HourlyValues(at(6, 0), null, null, null, null, null, null, null, null, null, null, null, null),
                null,
                null,
                null,
                new ReferenceScore.NotScorable(),
                false);
        DaySummary noTide =
                new DaySummary(at(6, 48), at(16, 35), TidePhase.WAKASHIO, null, List.of(), List.of(), false);

        String withTide = detailHtml(renderTable(tableWithCells(tideTableDay(), missing)), 0);
        String withoutTide = detailHtml(renderTable(tableWithCells(noTide, missing)), 0);

        assertThat(withTide)
                .containsSubsequence(
                        "風速", "—", "風向", "—", "最大瞬間風速", "—", "天気", "—", "降水量", "—", "有義波高", "—", "波の周期", "—", "波向", "—",
                        "うねりの波高", "—", "うねりの周期", "—", "うねりの波向", "—", "潮位", "—", "潮位の動き", "—")
                .doesNotContain("0.0")
                .doesNotContain(" cm")
                .doesNotContain("データなし");
        assertThat(withoutTide).containsSubsequence("潮位", "データなし", "潮位の動き", "データなし");
    }

    @Test
    void 算出不可の詳細は算出しなかったことを出し根拠の表を出さない() {
        String detail = detailHtml(
                renderTable(
                        tableWithCells(tideTableDay(), scoredCell(at(6, 0), new ReferenceScore.NotScorable(), false))),
                0);

        assertThat(detail)
                .contains("風速・有義波高・降水量がすべて欠けているため、スコアを算出していません")
                .doesNotContain("<table")
                .doesNotContain("基準点");
    }

    @Test
    void 詳細の根拠の表に採点項目ごとの項目名と判定に使った値と点数と判定の説明を7行出す() {
        List<ScoreBasis> bases = List.of(
                new ScoreBasis(ScoringItem.WIND_SPEED, -5, new Judgement.WindSpeed(6.2)),
                new ScoreBasis(
                        ScoringItem.WIND_DIRECTION,
                        -15,
                        new Judgement.WindDirection(WindRelation.HEADWIND, 6.2, SpotType.ROCKY, false)),
                new ScoreBasis(ScoringItem.WAVE_HEIGHT, 0, new Judgement.NoData()),
                new ScoreBasis(ScoringItem.PRECIPITATION, -5, new Judgement.Precipitation(0.5)),
                new ScoreBasis(
                        ScoringItem.MOVING_TIDE,
                        10,
                        new Judgement.MovingTide(new TideEvent(at(5, 12), 152.4), true, true)),
                new ScoreBasis(ScoringItem.TIDE_PHASE, 10, new Judgement.TidePhaseOfDay(TidePhase.OOSHIO)),
                new ScoreBasis(ScoringItem.MAZUME, 10, new Judgement.Mazume(at(6, 48), at(16, 35), true, false)));

        String detail = detailHtml(
                renderTable(tableWithCells(
                        tideTableDay(),
                        scoredCell(at(6, 0), new ReferenceScore.Scored(55, 50, 55, false, true, bases), false))),
                0);
        String body = evidenceBody(detail);

        assertThat(detail)
                .containsSubsequence(
                        "<th scope=\"col\">項目</th>",
                        "<th scope=\"col\">判定に使った値</th>",
                        "<th scope=\"col\">点数</th>",
                        "<th scope=\"col\">判定の説明</th>",
                        "<tbody>");
        assertThat(body.split("<tr", -1)).as("根拠の表の行").hasSize(8);
        assertThat(body.split("<th scope=\"row\"", -1)).as("行の見出し").hasSize(8);
        assertThat(body)
                .containsSubsequence(
                        "風速",
                        "6.2 m/s",
                        "-5",
                        "風速 6.2 m/s",
                        "風向",
                        "向かい風・6.2 m/s",
                        "-15",
                        "向かい風 6.2 m/s（磯）",
                        "有義波高",
                        "—",
                        "0",
                        "データなし",
                        "降水量",
                        "0.5 mm",
                        "-5",
                        "降水量 0.5 mm",
                        "潮が動く時間帯",
                        "満潮 05:12（152 cm・潮位表基準面）",
                        "+10",
                        "満潮 05:12 の前後",
                        "推定の満干",
                        "潮回り",
                        "大潮",
                        "+10",
                        "その日の潮回りは大潮",
                        "朝まずめ・夕まずめ",
                        "日の出 06:48・日の入り 16:35",
                        "+10",
                        "朝まずめ（日の出 06:48 の前後）")
                .doesNotContain("HEADWIND")
                .doesNotContain("ROCKY");
    }

    @Test
    void 判定の説明に風速の下限未満と前後の時間の外と夕まずめを出す() {
        List<ScoreBasis> bases = List.of(
                new ScoreBasis(ScoringItem.WIND_SPEED, 15, new Judgement.WindSpeed(2.0)),
                new ScoreBasis(
                        ScoringItem.WIND_DIRECTION,
                        0,
                        new Judgement.WindDirection(WindRelation.TAILWIND, 2.0, SpotType.BREAKWATER, true)),
                new ScoreBasis(ScoringItem.WAVE_HEIGHT, 5, new Judgement.WaveHeight(0.8, SpotType.BREAKWATER, false)),
                new ScoreBasis(ScoringItem.PRECIPITATION, 0, new Judgement.Precipitation(0.0)),
                new ScoreBasis(ScoringItem.MOVING_TIDE, 0, new Judgement.MovingTide(null, false, false)),
                new ScoreBasis(ScoringItem.TIDE_PHASE, -5, new Judgement.TidePhaseOfDay(TidePhase.KOSHIO)),
                new ScoreBasis(ScoringItem.MAZUME, 10, new Judgement.Mazume(at(6, 48), at(16, 35), false, true)));
        List<ScoreBasis> outsideMazume = basesWithPoints(0, 0, 0, 0, 0, 0, 0);

        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(16, 0), new ReferenceScore.Scored(75, 50, 75, false, false, bases), false),
                scoredCell(at(12, 0), new ReferenceScore.Scored(50, 50, 50, false, false, outsideMazume), false)));
        String body = evidenceBody(detailHtml(html, 0));

        assertThat(body)
                .containsSubsequence(
                        "追い風 2.0 m/s（堤防）。風速が下限未満のため採点しません",
                        "有義波高 0.8 m（堤防）",
                        "降水量 0.0 mm",
                        "前後に満干なし",
                        "満潮・干潮の前後の時間の外",
                        "その日の潮回りは小潮",
                        "夕まずめ（日の入り 16:35 の前後）")
                .doesNotContain("推定の満干");
        assertThat(evidenceBody(detailHtml(html, 1))).contains("日の出・日の入りの前後の時間の外");
    }

    @Test
    void 波高の根拠に予報地点が遠いことを遠方のときだけ併記する() {
        List<ScoreBasis> far = List.of(
                new ScoreBasis(ScoringItem.WIND_SPEED, 0, new Judgement.NoData()),
                new ScoreBasis(ScoringItem.WIND_DIRECTION, 0, new Judgement.NoData()),
                new ScoreBasis(ScoringItem.WAVE_HEIGHT, -20, new Judgement.WaveHeight(1.8, SpotType.SURF, true)),
                new ScoreBasis(ScoringItem.PRECIPITATION, 0, new Judgement.NoData()),
                new ScoreBasis(ScoringItem.MOVING_TIDE, 0, new Judgement.NoData()),
                new ScoreBasis(ScoringItem.TIDE_PHASE, 0, new Judgement.TidePhaseOfDay(TidePhase.NAKASHIO)),
                new ScoreBasis(ScoringItem.MAZUME, 0, new Judgement.NoData()));

        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(at(6, 0), new ReferenceScore.Scored(30, 50, 30, false, true, far), false),
                scoredCell(at(9, 0), scored(50, false, basesWithPoints(0, 0, 0, 0, 0, 0, 0)), false)));

        assertThat(evidenceBody(detailHtml(html, 0)))
                .containsSubsequence("有義波高", "1.8 m", "-20", "有義波高 1.8 m（サーフ）。波の予報地点が遠く、沖合の値です");
        assertThat(evidenceBody(detailHtml(html, 1))).doesNotContain("予報地点");
    }

    @Test
    void 詳細に基準点と範囲に収める前の合計と範囲に収めたことを出す() {
        String html = renderTable(tableWithCells(
                tideTableDay(),
                scoredCell(
                        at(6, 0),
                        new ReferenceScore.Scored(100, 50, 112, true, false, basesWithPoints(15, 5, 10, 0, 10, 10, 12)),
                        false),
                scoredCell(
                        at(9, 0),
                        new ReferenceScore.Scored(
                                0, 50, -20, true, false, basesWithPoints(-35, -15, -40, 0, 10, 0, 10)),
                        false),
                scoredCell(
                        at(12, 0),
                        new ReferenceScore.Scored(72, 50, 72, false, false, basesWithPoints(15, 5, -10, 0, 10, 2, 0)),
                        false)));

        assertThat(detailHtml(html, 0))
                .containsSubsequence(
                        "<tfoot>",
                        "<th scope=\"row\">基準点</th>",
                        "50",
                        "<th scope=\"row\">合計（範囲に収める前）</th>",
                        "112",
                        "</tfoot>",
                        "参考スコア",
                        "100",
                        "合計 112 を 0〜100 の範囲に収めて 100 にしました");
        assertThat(detailHtml(html, 1)).contains("合計 -20 を 0〜100 の範囲に収めて 0 にしました");
        assertThat(detailHtml(html, 2))
                .containsSubsequence("基準点", "50", "合計（範囲に収める前）", "72", "参考スコア", "72")
                .doesNotContain("範囲に収めて");
    }

    /// 一覧の n 番目（0 始まり）のセルの要約の HTML。詳細（Popover）の中身は含めない。
    private static String cellHtml(String html, int index) {
        String cell = wholeCellHtml(html, index);
        int detail = cell.indexOf(DETAIL_MARKER);
        return detail < 0 ? cell : cell.substring(0, detail);
    }

    /// 一覧の n 番目（0 始まり）のセルの詳細（Popover）の HTML。
    private static String detailHtml(String html, int index) {
        String cell = wholeCellHtml(html, index);
        int detail = cell.indexOf(DETAIL_MARKER);
        assertThat(detail).as("セル %d の詳細", index).isNotNegative();
        return cell.substring(cell.lastIndexOf("<div", detail));
    }

    private static String wholeCellHtml(String html, int index) {
        int start = -1;
        for (int i = 0; i <= index; i++) {
            start = html.indexOf("<td class=\"comparison-cell", start + 1);
            assertThat(start).as("セル %d", i).isNotNegative();
        }
        // 詳細の根拠の表にも td があるので、詳細があればその要素（中に div を持たない）を閉じた後の </td> までにする
        int detail = html.indexOf(DETAIL_MARKER, start);
        int next = html.indexOf("<td class=\"comparison-cell", start + 1);
        boolean hasDetail = detail >= 0 && (next < 0 || detail < next);
        int end = html.indexOf("</td>", hasDetail ? html.indexOf("</div>", detail) : start);
        return html.substring(start, end);
    }

    /// 詳細の根拠の表の本体（tbody）の HTML。
    private static String evidenceBody(String detail) {
        int start = detail.indexOf("<tbody>");
        assertThat(start).as("根拠の表").isNotNegative();
        return detail.substring(start, detail.indexOf("</tbody>", start));
    }

    /// 7 つの採点項目の根拠。判定は点数に関係しない最小のもの。
    private static List<ScoreBasis> basesWithPoints(int... points) {
        List<Judgement> judgements = List.of(
                new Judgement.WindSpeed(3.0),
                new Judgement.WindDirection(WindRelation.CROSSWIND, 3.0, SpotType.ROCKY, false),
                new Judgement.WaveHeight(1.0, SpotType.ROCKY, false),
                new Judgement.Precipitation(0.0),
                new Judgement.MovingTide(null, false, false),
                new Judgement.TidePhaseOfDay(TidePhase.OOSHIO),
                new Judgement.Mazume(at(6, 48), at(16, 35), false, false));
        ScoringItem[] items = ScoringItem.values();
        return IntStream.range(0, items.length)
                .mapToObj(i -> new ScoreBasis(items[i], points[i], judgements.get(i)))
                .toList();
    }

    private static ComparisonTable tableWithCells(DaySummary day, Cell... cells) {
        List<Cell> cellList = List.of(cells);
        return new ComparisonTable(
                selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()),
                cellList.stream().map(Cell::time).toList(),
                List.of(new SpotRow.Compared("城ヶ島", SpotType.ROCKY, day, cellList, List.of())),
                0,
                List.of());
    }

    private static Cell scoredCell(ZonedDateTime time, ReferenceScore score, boolean best) {
        return cell(
                time,
                values(time, 3.0, 0.0, 4.0, 0.0, 0, 1.0),
                CompassPoint.N,
                WindRelation.CROSSWIND,
                TideMovement.RISING,
                score,
                best);
    }

    private static Cell cell(
            ZonedDateTime time,
            HourlyValues values,
            @Nullable CompassPoint compassPoint,
            @Nullable WindRelation windRelation,
            @Nullable TideMovement tideMovement,
            ReferenceScore score,
            boolean best) {
        return new Cell(time, new CellConditions(values, compassPoint, windRelation, tideMovement), score, best);
    }

    private static HourlyValues values(
            ZonedDateTime time,
            double windSpeedMs,
            double windDirectionDeg,
            double windGustMs,
            double precipitationMm,
            int weatherCode,
            double waveHeightM) {
        return new HourlyValues(
                time,
                windSpeedMs,
                windDirectionDeg,
                windGustMs,
                precipitationMm,
                weatherCode,
                waveHeightM,
                90.0,
                7.0,
                0.8,
                120.0,
                10.0,
                120.0);
    }

    private static ReferenceScore.Scored scored(int score, boolean partial, List<ScoreBasis> bases) {
        return new ReferenceScore.Scored(score, 50, score, false, partial, bases);
    }

    private String renderTable(ComparisonTable table) {
        given(compareSpots.resolveSelection(any())).willReturn(table.selection());
        given(compareSpots.compare(table.selection())).willReturn(table);
        MvcTestResult result =
                mvc.get().uri("/comparison/table").header("HX-Request", "true").exchange();
        assertThat(result).hasStatusOk();
        return body(result);
    }

    private static ComparisonTable table(List<SpotRow> rows, int hiddenSpotCount) {
        return new ComparisonTable(
                selection(DAY, TimeInterval.HOURLY, TimeRange.DAYTIME, Set.of()),
                timeSlots(),
                rows,
                hiddenSpotCount,
                List.of());
    }

    private static List<ZonedDateTime> timeSlots() {
        return List.of(at(6, 0), at(9, 0));
    }

    private static SpotRow comparedRow(String name, SpotType type, DaySummary day, List<RowNotice> notices) {
        return new SpotRow.Compared(name, type, day, List.of(), notices);
    }

    private static DaySummary tideTableDay() {
        return new DaySummary(
                at(6, 48),
                at(16, 35),
                TidePhase.OOSHIO,
                TideDatum.TIDE_TABLE_DATUM,
                List.of(new TideEvent(at(5, 12), 152.4), new TideEvent(at(17, 40), 160.0)),
                List.of(new TideEvent(at(11, 20), 20.0)),
                false);
    }

    private static ZonedDateTime at(int hour, int minute) {
        return ZonedDateTime.of(DAY, LocalTime.of(hour, minute), TOKYO);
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
