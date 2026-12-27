package com.letsgofishing.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.conditions.Attribution;
import com.letsgofishing.conditions.ConditionsQuery;
import com.letsgofishing.conditions.DailyConditions;
import com.letsgofishing.conditions.HourlyConditions;
import com.letsgofishing.conditions.MarineConditions;
import com.letsgofishing.conditions.MarineConditionsUseCase;
import com.letsgofishing.conditions.SourceStatus;
import com.letsgofishing.conditions.SourceStatuses;
import com.letsgofishing.conditions.StationSelection;
import com.letsgofishing.conditions.TideDatum;
import com.letsgofishing.conditions.TideEvent;
import com.letsgofishing.conditions.TideInfo;
import com.letsgofishing.conditions.TidePhase;
import com.letsgofishing.conditions.TideSource;
import com.letsgofishing.conditions.TideStationRef;
import com.letsgofishing.conditions.WaveForecastPoint;
import com.letsgofishing.core.AppTime;
import com.letsgofishing.core.Coordinates;
import com.letsgofishing.e2e.E2ETestBase;
import com.letsgofishing.spots.ManageSpotsUseCase;
import com.letsgofishing.spots.SpotDraft;
import com.letsgofishing.spots.SpotType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.convention.TestBean;

/// 比較画面の読み込み、選択の切り替えと URL、セルの詳細を、ブラウザで操作して確かめる（spot-comparison design「テスト戦略」の「E2E テスト」）。
///
/// 条件データは、固定の条件データを返すテスト用の [MarineConditionsUseCase] の Bean に差し替える。conditions は外部 API を呼ばず、
/// テストからネットワークに出ない（conditions のふるまいは conditions の自分のテストで確かめている）。
///
/// 時計は 2026-12-15 08:00（Asia/Tokyo）に固定する。比較できる日付は 12/15〜12/18 で、指定がなければ翌日の 12/16 を出す。
class ComparisonE2ETest extends E2ETestBase {

    /// 固定した時計の今日（Asia/Tokyo）。
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    /// 名前順で先になる釣り場。登録は後にする。
    private static final String FIRST_BY_NAME = "E2E の釣り場 あ";

    /// 名前順で後になる釣り場。登録は先にする。
    private static final String SECOND_BY_NAME = "E2E の釣り場 い";

    /// 条件データの応答を止めておく門。開いていれば（数が 0 なら）すぐに応答する。
    private static volatile CountDownLatch conditionsGate = new CountDownLatch(0);

    @TestBean(name = "clock")
    Clock clock;

    @TestBean(name = "marineConditionsUseCase")
    MarineConditionsUseCase marineConditionsUseCase;

    @Autowired
    private ManageSpotsUseCase manageSpots;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-14T23:00:00Z"), AppTime.ZONE);
    }

    static MarineConditionsUseCase marineConditionsUseCase() {
        return new FixedMarineConditions();
    }

    @BeforeEach
    void registerSpots() {
        conditionsGate = new CountDownLatch(0);
        manageSpots.register(
                new SpotDraft(SECOND_BY_NAME, new Coordinates(35.14, 139.61), SpotType.ROCKY, 180, null, true, null));
        manageSpots.register(new SpotDraft(
                FIRST_BY_NAME, new Coordinates(35.30, 139.48), SpotType.BREAKWATER, 200, null, true, null));
    }

    @AfterEach
    void openGate() {
        conditionsGate.countDown();
    }

    @Test
    void 開くと読み込み中の後に比較対象の2つの釣り場が名前順に並ぶ() {
        // 条件データの応答を止めて、枠だけが先に出ることを確かめる（spot-comparison 要件 11.1）
        CountDownLatch gate = new CountDownLatch(1);
        conditionsGate = gate;
        open("/comparison");

        Locator area = page.locator("#comparison-table");
        PlaywrightAssertions.assertThat(page.locator("h1")).hasText("釣り場の比較");
        PlaywrightAssertions.assertThat(page.locator("form.comparison-selection"))
                .isVisible();
        PlaywrightAssertions.assertThat(area.locator(".comparison-loading")).isVisible();
        PlaywrightAssertions.assertThat(area.locator(".comparison-loading")).hasText("一覧を読み込み中です…");
        PlaywrightAssertions.assertThat(area.locator("table.comparison-grid")).hasCount(0);

        // 条件データが返ると、読み込み中の表示が消えて一覧が出る。2 つの釣り場が名前順に並ぶ（spot-comparison 要件 1.1）
        gate.countDown();
        Locator names = area.locator("table.comparison-grid tbody .spot-name");
        PlaywrightAssertions.assertThat(names).hasText(new String[] {FIRST_BY_NAME, SECOND_BY_NAME});
        PlaywrightAssertions.assertThat(area.locator(".comparison-loading")).isHidden();
        // 指定がなければ翌日・1 時間ごと・日中（05:00〜19:00 の 15 列）
        assertThat(columnHeaders()).hasSize(15).startsWith("05:00").endsWith("19:00");
        // 枠の状態の行（role="status"）が、一覧の応答の入れ子の hx-swap-oob で書き換わる
        PlaywrightAssertions.assertThat(page.locator("#comparison-status[role=status]"))
                .hasText(Pattern.compile("^12/16（.）の一覧を表示しました（釣り場 2 件）$"));

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 切り替えるとページを読み直さずに一覧だけが変わりURLのクエリが変わりそのURLを開き直すと同じ選択で出る() {
        // 不正な日付で開くと、既定値（翌日）で出して無効だったことを告げる。URL は解釈した後の選択になる
        open("/comparison?date=bogus");
        Locator pageNotice = page.locator("#comparison-page-notice");
        PlaywrightAssertions.assertThat(pageNotice).containsText("日付の指定が無効だったため");
        waitForTable(15);
        // 最初の一覧の読み込みでは枠の告知を消さない
        PlaywrightAssertions.assertThat(pageNotice).containsText("日付の指定が無効だったため");
        PlaywrightAssertions.assertThat(page)
                .hasURL(Pattern.compile(".*/comparison\\?date=" + TODAY.plusDays(1) + "&interval=1h&range=daytime$"));
        page.evaluate("() => { window.__notReloaded = true; }");

        // 表示間隔を 3 時間ごとにすると、日中の 06:00〜18:00 の 5 列になる（spot-comparison 要件 2.4、2.7）
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("3 時間ごと"))
                .check();
        PlaywrightAssertions.assertThat(page)
                .hasURL(Pattern.compile(".*/comparison\\?date=" + TODAY.plusDays(1) + "&interval=3h&range=daytime$"));
        assertThat(waitForTable(5)).containsExactly("06:00", "09:00", "12:00", "15:00", "18:00");
        // 選択の操作で読み込み直すと、開いた URL についての枠の告知は消える
        PlaywrightAssertions.assertThat(pageNotice).isEmpty();
        PlaywrightAssertions.assertThat(page.locator("#comparison-table .notice"))
                .hasCount(0);

        // 表示範囲を終日にすると、00:00〜21:00 の 8 列になる（spot-comparison 要件 2.5、2.7）
        page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName("終日"))
                .check();
        PlaywrightAssertions.assertThat(page)
                .hasURL(Pattern.compile(".*/comparison\\?date=" + TODAY.plusDays(1) + "&interval=3h&range=all$"));
        assertThat(waitForTable(8)).startsWith("00:00").endsWith("21:00");

        // 日付を 3 日後にすると、その日の一覧になる（spot-comparison 要件 2.7）
        LocalDate lastDate = TODAY.plusDays(3);
        page.locator("input[name=date][value=\"" + lastDate + "\"]").check();
        PlaywrightAssertions.assertThat(page)
                .hasURL(Pattern.compile(".*/comparison\\?date=" + lastDate + "&interval=3h&range=all$"));
        PlaywrightAssertions.assertThat(page.locator("#comparison-status"))
                .hasText(Pattern.compile("^12/18（.）の一覧を表示しました（釣り場 2 件）$"));
        PlaywrightAssertions.assertThat(page.locator("#detail-0-0 h3")).hasText(FIRST_BY_NAME + " 12/18 00:00 の詳細");
        assertThat(columnHeaders()).hasSize(8);

        // ここまでページは読み直されていない。一覧の要素の外（見出しと選択の操作）はそのまま
        assertThat(page.evaluate("() => window.__notReloaded === true")).isEqualTo(true);
        PlaywrightAssertions.assertThat(page.locator("h1")).hasText("釣り場の比較");

        // その URL を開き直すと、同じ選択で出る（spot-comparison 要件 2.8）
        String url = page.url();
        page.navigate(url);
        assertThat(waitForTable(8)).startsWith("00:00").endsWith("21:00");
        assertThat(page.evaluate("() => window.__notReloaded === true")).isEqualTo(false);
        PlaywrightAssertions.assertThat(page.locator("input[name=date][value=\"" + lastDate + "\"]"))
                .isChecked();
        PlaywrightAssertions.assertThat(page.locator("input[name=interval][value=\"3h\"]"))
                .isChecked();
        PlaywrightAssertions.assertThat(page.locator("input[name=range][value=\"all\"]"))
                .isChecked();
        PlaywrightAssertions.assertThat(page.locator("#comparison-status"))
                .hasText(Pattern.compile("^12/18（.）の一覧を表示しました（釣り場 2 件）$"));
        PlaywrightAssertions.assertThat(pageNotice).isEmpty();
        assertThat(URI.create(page.url()).getQuery()).isEqualTo(URI.create(url).getQuery());

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void セルを押すと詳細が開き根拠の表と合計が出る() {
        open("/comparison");
        waitForTable(15);

        // 名前順で先の釣り場（1 行目）の 06:00（2 列目）のセル
        Locator detail = page.locator("#detail-0-1");
        PlaywrightAssertions.assertThat(detail).isHidden();
        page.locator("table.comparison-grid > tbody > tr")
                .nth(0)
                .locator("td.comparison-cell")
                .nth(1)
                .locator("button.cell-button")
                .click();

        // 詳細が開く（spot-comparison 要件 3.6）
        PlaywrightAssertions.assertThat(detail).isVisible();
        PlaywrightAssertions.assertThat(detail.locator("h3")).hasText(FIRST_BY_NAME + " 12/16 06:00 の詳細");

        // 根拠の表に、項目名・判定に使った値・点数・判定の説明が出る（spot-comparison 要件 6.3）
        Locator evidence = detail.locator("table.cell-detail-evidence");
        PlaywrightAssertions.assertThat(evidence.locator("caption")).hasText("スコアの根拠");
        Locator windSpeedRow = evidence.locator("tbody tr")
                .filter(new Locator.FilterOptions()
                        .setHas(page.locator("th", new Page.LocatorOptions().setHasText(Pattern.compile("^風速$")))));
        PlaywrightAssertions.assertThat(windSpeedRow.locator("td"))
                .hasText(new String[] {"3.2 m/s", "+5", "風速 3.2 m/s"});
        Locator basisRows = evidence.locator("tbody tr");
        assertThat(basisRows.count()).isGreaterThan(1);
        int sum = 0;
        for (Locator row : basisRows.all()) {
            PlaywrightAssertions.assertThat(row.locator("th")).not().isEmpty();
            List<String> cells = row.locator("td").allInnerTexts();
            assertThat(cells).hasSize(3).allSatisfy(text -> assertThat(text).isNotBlank());
            sum += Integer.parseInt(cells.get(1).strip());
        }

        // 基準点と各項目の点数の合計が、範囲に収める前の合計と一致する（spot-comparison 要件 6.3、6.4）
        Locator footer = evidence.locator("tfoot tr");
        PlaywrightAssertions.assertThat(footer.nth(0).locator("th")).hasText("基準点");
        PlaywrightAssertions.assertThat(footer.nth(1).locator("th")).hasText("合計（範囲に収める前）");
        int base = Integer.parseInt(
                footer.nth(0).locator(".cell-detail-points").innerText().strip());
        int total = Integer.parseInt(
                footer.nth(1).locator(".cell-detail-points").innerText().strip());
        assertThat(base).isEqualTo(50);
        assertThat(total).isEqualTo(base + sum);
        PlaywrightAssertions.assertThat(detail.locator(".cell-detail-score")).containsText("参考スコア");

        // 閉じると詳細が隠れる
        detail.locator("button.cell-detail-close").click();
        PlaywrightAssertions.assertThat(detail).isHidden();

        assertThat(blockedRequests()).isEmpty();
    }

    /// 一覧に指定の数の時間帯の列が出るのを待ち、列の見出し（HH:mm）を返す。
    private List<String> waitForTable(int timeSlots) {
        Locator headers = page.locator("#comparison-table table.comparison-grid > thead > tr > th");
        PlaywrightAssertions.assertThat(headers).hasCount(timeSlots + 1);
        PlaywrightAssertions.assertThat(page.locator("#comparison-table tbody .spot-name"))
                .hasText(new String[] {FIRST_BY_NAME, SECOND_BY_NAME});
        return columnHeaders();
    }

    /// 一覧の時間帯の列の見出し（釣り場の列を除く）。
    private List<String> columnHeaders() {
        List<String> headers = page.locator("#comparison-table table.comparison-grid > thead > tr > th")
                .allInnerTexts();
        return headers.subList(1, headers.size());
    }

    /// 要求された期間の各日について、同じ形の固定の条件データを返す。
    ///
    /// - 時間別: 風速は 0 時の 2.0 m/s から 1 時間ごとに 0.2 m/s ずつ強まる。風向は南（180°）、波高 0.8 m、降水なし、晴れ
    /// - 日別: 満潮 06:00・18:00、干潮 00:00・12:00、日の出 06:40、日の入り 16:35、大潮
    /// - 取得状態はすべて正常。波の予報地点は近く、潮位は潮位表基準面
    private static final class FixedMarineConditions implements MarineConditionsUseCase {

        private static final Attribution ATTRIBUTION =
                new Attribution("e2e", "E2E の固定の条件データ", URI.create("https://example.com/e2e"), "CC BY 4.0");

        @Override
        public MarineConditions get(ConditionsQuery query) {
            awaitGate();
            List<HourlyConditions> hourly = new ArrayList<>();
            List<DailyConditions> daily = new ArrayList<>();
            for (LocalDate date = query.startDate(); !date.isAfter(query.endDate()); date = date.plusDays(1)) {
                for (int hour = 0; hour < 24; hour++) {
                    hourly.add(new HourlyConditions(
                            at(date, hour, 0),
                            2.0 + hour * 0.2,
                            180.0,
                            4.0 + hour * 0.2,
                            0.0,
                            1,
                            12.0,
                            0.8,
                            170.0,
                            7.0,
                            0.5,
                            160.0,
                            10.0,
                            100.0 + 50.0 * Math.cos(Math.PI * hour / 6.0 - Math.PI)));
                }
                daily.add(new DailyConditions(
                        date,
                        List.of(new TideEvent(at(date, 6, 0), 150.0), new TideEvent(at(date, 18, 0), 150.0)),
                        List.of(new TideEvent(at(date, 0, 0), 50.0), new TideEvent(at(date, 12, 0), 50.0)),
                        false,
                        at(date, 6, 40),
                        at(date, 16, 35),
                        14.0,
                        TidePhase.OOSHIO));
            }
            ZonedDateTime fetchedAt = ZonedDateTime.of(TODAY, LocalTime.of(7, 0), AppTime.ZONE);
            SourceStatus ok = SourceStatus.ok(fetchedAt);
            return new MarineConditions(
                    MarineConditions.SCHEMA_VERSION,
                    query,
                    hourly,
                    daily,
                    new SourceStatuses(ok, ok, ok),
                    new WaveForecastPoint(query.location(), 2.0, false),
                    new TideInfo(
                            TideSource.JMA_TIDE_TABLE,
                            TideDatum.TIDE_TABLE_DATUM,
                            new TideStationRef("E2", "E2E の観測地点", query.location(), 5.0),
                            StationSelection.NEAREST,
                            null),
                    List.of(ATTRIBUTION));
        }

        @Override
        public List<Attribution> attributions() {
            return List.of(ATTRIBUTION);
        }

        private static ZonedDateTime at(LocalDate date, int hour, int minute) {
            return ZonedDateTime.of(date, LocalTime.of(hour, minute), AppTime.ZONE);
        }

        private static void awaitGate() {
            try {
                if (!conditionsGate.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("条件データの門が開かなかった");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }
}
