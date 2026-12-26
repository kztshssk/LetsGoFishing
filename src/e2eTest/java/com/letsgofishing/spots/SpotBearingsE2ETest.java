package com.letsgofishing.spots;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.e2e.E2ETestBase;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.BoundingBox;
import com.microsoft.playwright.options.Position;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/// 方位の欄の追加・削除・増減・行ごとの地図での指定と、欄ごとの矢印を、ブラウザで操作して確かめる（spot-registry design「テスト戦略」の
/// 「E2E テスト」の方位の欄、「方位の欄の操作（方位、ブラウザの中）」「地図による方位の指定（ブラウザの中）」）。
class SpotBearingsE2ETest extends E2ETestBase {

    private Locator map;
    private Locator rows;
    private Locator addButton;

    @Test
    void 新規は180の欄が1つで削除できず追加で欄と矢印が増え4つで追加できなくなる() {
        openNewForm();

        // 新規は 180 の欄が 1 つで、1 つしかないので削除のボタンは無効（spot-registry 要件 3.7、3.11）
        PlaywrightAssertions.assertThat(rows).hasCount(1);
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("180");
        PlaywrightAssertions.assertThat(button("方位 1 を削除")).isDisabled();
        PlaywrightAssertions.assertThat(addButton).isEnabled();

        // 位置を指定すると、欄の矢印が描かれる
        map.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-has-marker", "true");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180");
        PlaywrightAssertions.assertThat(arrows()).hasCount(1);

        // 追加すると 180 の欄と矢印が増え、削除できるようになる（spot-registry 要件 3.8、3.3）
        addButton.click();
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("180");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180");
        PlaywrightAssertions.assertThat(arrows()).hasCount(2);
        PlaywrightAssertions.assertThat(button("方位 1 を削除")).isEnabled();
        PlaywrightAssertions.assertThat(button("方位 2 を削除")).isEnabled();

        // 4 つになると、追加のボタンが無効になる（spot-registry 要件 3.9）
        addButton.click();
        PlaywrightAssertions.assertThat(addButton).isEnabled();
        addButton.click();
        PlaywrightAssertions.assertThat(rows).hasCount(4);
        PlaywrightAssertions.assertThat(bearing(3)).hasValue("180");
        PlaywrightAssertions.assertThat(addButton).isDisabled();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180,180,180");
        PlaywrightAssertions.assertThat(arrows()).hasCount(4);

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 増減のボタンで0から359の範囲を一周し使えない値は180を起点にして押すたびに矢印が回る() {
        openNewForm();
        map.click();
        addButton.click();
        addButton.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180,180");

        // 359 で ▲ → 4（spot-registry 要件 3.13）
        bearing(0).fill("359");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "359,180,180");
        button("方位 1 を 5° 増やす").click();
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("4");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "4,180,180");

        // 2 で ▼▼ → 317（spot-registry 要件 3.13）
        bearing(1).fill("2");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "4,2,180");
        button("方位 2 を 45° 減らす").click();
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("317");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "4,317,180");

        // 空欄で ▲ → 185。空欄の間はその欄の矢印だけが消える（spot-registry 要件 3.3、3.14）
        bearing(2).fill("");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "4,317");
        PlaywrightAssertions.assertThat(arrows()).hasCount(2);
        button("方位 3 を 5° 増やす").click();
        PlaywrightAssertions.assertThat(bearing(2)).hasValue("185");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "4,317,185");
        PlaywrightAssertions.assertThat(arrows()).hasCount(3);

        // 1 つ目の行を削除すると、見出しとボタンのラベルの番号が 1 から振り直される（spot-registry 要件 3.10）
        button("方位 1 を削除").click();
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(rows.locator(".bearing-row-label")).hasText(new String[] {"方位 1", "方位 2"});
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("317");
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("185");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "317,185");
        PlaywrightAssertions.assertThat(button("方位 3 を 5° 増やす")).hasCount(0);
        PlaywrightAssertions.assertThat(button("方位 3 を削除")).hasCount(0);
        PlaywrightAssertions.assertThat(rows.nth(0).locator("button[aria-label=\"方位 1 を 45° 減らす\"]"))
                .hasCount(1);
        PlaywrightAssertions.assertThat(rows.nth(1).locator("button[aria-label=\"方位 2 を 5° 増やす\"]"))
                .hasCount(1);

        // "abc" で ▼ → 175。振り直した番号のボタンで、元の 2 つ目の行（今の方位 1）を操作する（spot-registry 要件 3.14）
        bearing(0).fill("abc");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "185");
        button("方位 1 を 5° 減らす").click();
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("175");
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("185");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "175,185");

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 方位の2つ目の行の地図での指定はその欄にだけ入り行を削除すると欄と矢印が消えて名前が振り直される() {
        openNewForm();
        map.click();
        addButton.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180");

        // 2 つ目の行の地図での指定で、位置の真東をクリックすると 2 つ目の欄だけが 90 前後になる（spot-registry 要件 3.4）。
        // 日本全体の表示では、位置から離れた点ほど大円の向きでずれるので、位置の近くをクリックする
        Locator pick1 = button("方位 1 を地図で指定");
        Locator pick2 = button("方位 2 を地図で指定");
        pick2.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-picking", "1");
        PlaywrightAssertions.assertThat(pick2).hasAttribute("aria-pressed", "true");
        PlaywrightAssertions.assertThat(pick1).hasAttribute("aria-pressed", "false");
        Position marker = markerPositionInMap();
        map.click(new Locator.ClickOptions().setPosition(marker.x + 50, marker.y));
        PlaywrightAssertions.assertThat(map).hasAttribute("data-picking", "");
        PlaywrightAssertions.assertThat(pick2).hasAttribute("aria-pressed", "false");
        PlaywrightAssertions.assertThat(bearing(1)).not().hasValue("180");
        int picked = Integer.parseInt(bearing(1).inputValue());
        assertThat(picked).isBetween(85, 95);
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("180");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180," + picked);

        // 3 つ目の行を足して 270 にする
        addButton.click();
        bearing(2).fill("270");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180," + picked + ",270");
        PlaywrightAssertions.assertThat(arrows()).hasCount(3);

        // 2 つ目の行を指定中に削除すると、モードを抜け、その欄と矢印が消え、残りの欄の名前が
        // seawardBearingsDeg[0] から振り直される（spot-registry 要件 3.10）
        pick2.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-picking", "1");
        button("方位 2 を削除").click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-picking", "");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        Locator inputs = rows.locator("input");
        PlaywrightAssertions.assertThat(inputs).hasCount(2);
        PlaywrightAssertions.assertThat(inputs.nth(0)).hasAttribute("name", "seawardBearingsDeg[0]");
        PlaywrightAssertions.assertThat(inputs.nth(1)).hasAttribute("name", "seawardBearingsDeg[1]");
        PlaywrightAssertions.assertThat(inputs.nth(1)).hasAttribute("id", "seawardBearingsDeg1");
        PlaywrightAssertions.assertThat(inputs.nth(0)).hasValue("180");
        PlaywrightAssertions.assertThat(inputs.nth(1)).hasValue("270");
        PlaywrightAssertions.assertThat(page.locator("[name=\"seawardBearingsDeg[2]\"]"))
                .hasCount(0);
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,270");
        PlaywrightAssertions.assertThat(arrows()).hasCount(2);
        PlaywrightAssertions.assertThat(page.locator("label[for=\"seawardBearingsDeg1\"]"))
                .hasText("方位 2");

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 方位を90と270で保存すると一覧とポップアップに両方の方位が出て編集の画面に2つの欄と矢印が戻る() {
        String name = "E2E の磯 方位2つ";
        openNewForm();
        page.locator("#name").fill(name);
        page.locator("#type").selectOption("ROCKY");
        map.click();
        bearing(0).fill("90");
        addButton.click();
        bearing(1).fill("270");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "90,270");
        page.locator("#spot-form button[type=submit]").click();

        // 一覧に「90°・270°」が出る（spot-registry 要件 4.1）
        page.waitForURL(Pattern.compile(".*/spots$"));
        Locator row = page.locator("table.spots tbody tr").filter(new Locator.FilterOptions().setHasText(name));
        PlaywrightAssertions.assertThat(row).hasCount(1);
        PlaywrightAssertions.assertThat(row).containsText("90°・270°");

        // マーカーのポップアップに両方の方位が出る（spot-registry 要件 4.3）
        Locator listMap = page.locator("#spot-list-map[data-map-ready=\"true\"]");
        PlaywrightAssertions.assertThat(listMap).hasAttribute("data-marker-count", "1");
        listMap.scrollIntoViewIfNeeded();
        listMap.locator("img.leaflet-marker-icon[title=\"" + name + "\"]").click();
        Locator popup = listMap.locator(".leaflet-popup .spot-popup");
        PlaywrightAssertions.assertThat(popup.locator(".spot-popup-bearing")).hasText("海側の方位 90°・270°");

        // 編集の画面に 2 つの欄と 2 つの矢印が戻る（spot-registry 要件 5.1）
        popup.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("編集する"))
                .click();
        page.waitForURL(Pattern.compile(".*/spots/[^/]+/edit$"));
        waitForFormMap();
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("90");
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("270");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-has-marker", "true");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "90,270");
        PlaywrightAssertions.assertThat(arrows()).hasCount(2);

        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 同じ値の2つの方位で保存するとエラーとともに2つの欄と矢印が残る() {
        openNewForm();
        page.locator("#name").fill("E2E の堤防 同じ方位");
        // 種別を選び、方位の重複だけで 422 になるようにする
        page.locator("#type").selectOption("ROCKY");
        map.click();
        addButton.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180");

        Response response = page.waitForResponse(
                r -> "POST".equals(r.request().method()) && r.url().endsWith("/spots"),
                () -> page.locator("#spot-form button[type=submit]").click());
        assertThat(response.status()).isEqualTo(422);

        // 重複のエラーが方位のまとまりの先頭に出て、2 つの欄と矢印が残る（spot-registry 要件 2.13、2.9）
        waitForFormMap();
        PlaywrightAssertions.assertThat(page.locator("#seaward-bearings-errors"))
                .containsText("同じ値の海側の方位があります");
        PlaywrightAssertions.assertThat(rows).hasCount(2);
        PlaywrightAssertions.assertThat(bearing(0)).hasValue("180");
        PlaywrightAssertions.assertThat(bearing(1)).hasValue("180");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-has-marker", "true");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-arrow-degs", "180,180");
        PlaywrightAssertions.assertThat(arrows()).hasCount(2);

        assertThat(blockedRequests()).isEmpty();
    }

    private void openNewForm() {
        open("/spots/new");
        waitForFormMap();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-has-marker", "false");
    }

    /// フォームの地図と方位の欄の部品の初期化が終わるのを待つ。方位 1 の地図での指定のボタンは、スクリプトが動くと表示される。
    private void waitForFormMap() {
        map = page.locator("#spot-form-map[data-map-ready=\"true\"]");
        rows = page.locator("#seaward-bearings [data-bearing-rows] > [data-bearing-row]");
        addButton = page.locator("#seaward-bearings [data-bearing-add]");
        PlaywrightAssertions.assertThat(button("方位 1 を地図で指定")).isVisible();
        map.scrollIntoViewIfNeeded();
    }

    /// 画面の並びで index 番目（0 から）の方位の欄。
    private Locator bearing(int index) {
        return page.locator("#seawardBearingsDeg" + index);
    }

    /// アクセシブルな名前（`aria-label`）が name と一致するボタン。
    private Locator button(String name) {
        return page.getByRole(AriaRole.BUTTON, exactName(name));
    }

    private static Page.GetByRoleOptions exactName(String name) {
        return new Page.GetByRoleOptions().setName(name).setExact(true);
    }

    /// フォームの地図に描かれた方位の矢印。
    private Locator arrows() {
        return map.locator(".bearing-arrow");
    }

    /// マーカーが指す位置（アイコンの下端の中央）の、地図の要素の中での座標。
    private Position markerPositionInMap() {
        BoundingBox mapBox = map.boundingBox();
        BoundingBox icon = map.locator("img.leaflet-marker-icon").boundingBox();
        return new Position(icon.x + icon.width / 2 - mapBox.x, icon.y + icon.height - mapBox.y);
    }
}
