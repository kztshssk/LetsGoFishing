package com.letsgofishing.comparison.adapter.in.web;

import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.ComparisonTable;
import com.letsgofishing.comparison.Selection;
import com.letsgofishing.comparison.SelectionInput;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

/// 比較画面の枠と、一覧の部分 HTML（spot-comparison design「ComparisonController」）。
///
/// - 枠（`GET /comparison`）は選択の解釈だけを行い、条件データを待たずに返す。一覧は枠の中の要素が
///   `hx-trigger="load"` で後から読み込む（spot-comparison 要件 11.1）
/// - 一覧（`GET /comparison/table`）は選択の操作の変更でも呼ばれ、一覧の要素だけを差し替える。応答の `HX-Replace-Url` に
///   解釈した後の選択を入れ、履歴を増やさずにページの URL に反映する（spot-comparison 要件 2.7、2.8）
///
/// クエリは文字列のまま受けて型の変換をしない。不正な値は 400 にせず、ユースケースが既定値に置き換えて無効だった項目を返す
/// （spot-comparison 要件 2.9）。想定外の失敗は core の共通のハンドラがエラーの部分 HTML にし、一覧の要素に入る（spot-comparison 要件 11.4）。
@Controller
class ComparisonController {

    static final String PAGE_VIEW = "comparison/page";

    static final String TABLE_VIEW = "comparison/fragments/table :: table";

    static final String HX_REPLACE_URL_HEADER = "HX-Replace-Url";

    private final CompareSpotsUseCase compareSpots;

    ComparisonController(CompareSpotsUseCase compareSpots) {
        this.compareSpots = compareSpots;
    }

    @GetMapping("/comparison")
    String page(
            @RequestParam(required = false) @Nullable String date,
            @RequestParam(required = false) @Nullable String interval,
            @RequestParam(required = false) @Nullable String range,
            Model model) {
        model.addAttribute("selection", compareSpots.resolveSelection(new SelectionInput(date, interval, range)));
        model.addAttribute("intervals", TimeInterval.values());
        model.addAttribute("ranges", TimeRange.values());
        return PAGE_VIEW;
    }

    @GetMapping("/comparison/table")
    String table(
            @RequestParam(required = false) @Nullable String date,
            @RequestParam(required = false) @Nullable String interval,
            @RequestParam(required = false) @Nullable String range,
            Model model,
            HttpServletResponse response) {
        Selection selection = compareSpots.resolveSelection(new SelectionInput(date, interval, range));
        ComparisonTable table = compareSpots.compare(selection);
        model.addAttribute("selection", selection);
        model.addAttribute("table", table);
        response.setHeader(HX_REPLACE_URL_HEADER, pageUrl(selection));
        return TABLE_VIEW;
    }

    /// 解釈した後の選択で開き直せる比較画面の URL。既定値に置き換えた項目も、置き換えた後の値で入れる。
    static String pageUrl(Selection selection) {
        return UriComponentsBuilder.fromPath("/comparison")
                .queryParam("date", selection.date())
                .queryParam("interval", selection.interval().id())
                .queryParam("range", selection.range().id())
                .build()
                .toUriString();
    }
}
