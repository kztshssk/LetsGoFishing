package com.letsgofishing.spots;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.e2e.E2ETestBase;
import com.microsoft.playwright.Clock;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/// 地図の初期範囲を、ブラウザで現在地を与えて確かめる（spot-registry 要件 4.4、9.1〜9.8、design「地図の初期範囲（#53、ブラウザとサーバー）」、
/// design「テスト戦略」の「E2E テスト」の地図の初期範囲）。
class InitialMapExtentE2ETest extends E2ETestBase {

    /// 横浜市の付近（内陸寄り。境界データの海岸線が粗いため）。
    private static final double YOKOHAMA_LATITUDE = 35.44;

    private static final double YOKOHAMA_LONGITUDE = 139.6;

    /// 太平洋の沖合（日本全体の範囲の中だが、どの都道府県の区域にも入らない）。
    private static final double OFFSHORE_LATITUDE = 35.0;

    private static final double OFFSHORE_LONGITUDE = 150.0;

    /// 神奈川県の区域の範囲（サーバーが横浜市の付近に返す範囲）。
    private static final Extent KANAGAWA = new Extent(35.117, 138.900, 35.654, 139.787);

    /// 日本全体（core/base-map.js の `JAPAN_BOUNDS`）。
    private static final Extent JAPAN = new Extent(20, 122, 46, 154);

    /// Leaflet の地図を作るたびに `window.__e2eMaps` へ入れる。本番のコードに手を入れずに地図の表示範囲を読むため、
    /// Leaflet がグローバルの `L` を置いた時点で `L.Map.addInitHook` を登録する。
    private static final String CAPTURE_LEAFLET_MAPS = """
            (() => {
              const maps = [];
              window.__e2eMaps = maps;
              let leaflet;
              Object.defineProperty(window, "L", {
                configurable: true,
                get: () => leaflet,
                set(value) {
                  leaflet = value;
                  if (value && value.Map && typeof value.Map.addInitHook === "function") {
                    value.Map.addInitHook(function () {
                      maps.push(this);
                    });
                  }
                },
              });
            })();
            """;

    private static final String STATE = "data-initial-map-extent";

    /// 打ち切りのテストで止めておく時計の起点（2026-12-25T00:00:00+09:00 のエポックミリ秒）。
    private static final long CLOCK_START = 1_798_124_400_000L;

    @Autowired
    private ManageSpotsUseCase manageSpots;

    private final List<String> extentRequests = new CopyOnWriteArrayList<>();

    @Test
    void 現在地を許可すると新規登録の画面と0件の一覧の地図が神奈川県の範囲へ移る() {
        grantGeolocation(YOKOHAMA_LATITUDE, YOKOHAMA_LONGITUDE);
        preparePage();

        // 新規登録の画面（spot-registry 要件 9.1、9.3）
        Locator formMap = openMap("/spots/new", "spot-form-map");
        PlaywrightAssertions.assertThat(formMap).hasAttribute(STATE, "applied");
        assertShowsKanagawa("spot-form-map");

        // 0件の一覧（spot-registry 要件 4.4、9.1、9.3）
        Locator listMap = openMap("/spots", "spot-list-map");
        PlaywrightAssertions.assertThat(listMap).hasAttribute("data-marker-count", "0");
        PlaywrightAssertions.assertThat(listMap).hasAttribute(STATE, "applied");
        assertShowsKanagawa("spot-list-map");

        assertThat(extentRequests).hasSize(2);
        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 現在地の許可がないと日本全体のままでフォームの入力と保存ができる() {
        denyGeolocation();
        preparePage();

        Locator map = openMap("/spots/new", "spot-form-map");
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "unavailable");
        assertThat(geolocationRequestCount()).isEqualTo(1);
        assertShowsJapan(mapBounds("spot-form-map"));

        // ほかの操作は妨げられない（spot-registry 要件 9.4）
        map.click();
        PlaywrightAssertions.assertThat(map).hasAttribute("data-has-marker", "true");
        String name = "E2E の堤防 現在地なし";
        page.locator("#name").fill(name);
        page.locator("#type").selectOption("BREAKWATER");
        page.locator("#seawardBearingsDeg0").fill("90");
        page.locator("#spot-form button[type=submit]").click();
        page.waitForURL(Pattern.compile(".*/spots$"));
        PlaywrightAssertions.assertThat(
                        page.locator("table.spots tbody tr").filter(new Locator.FilterOptions().setHasText(name)))
                .hasCount(1);

        assertThat(extentRequests).isEmpty();
        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 沖合の現在地では日本全体のまま() {
        grantGeolocation(OFFSHORE_LATITUDE, OFFSHORE_LONGITUDE);
        preparePage();

        Locator map = openMap("/spots/new", "spot-form-map");
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "outside");
        assertShowsJapan(mapBounds("spot-form-map"));

        // サーバーに問い合わせた上で、どの区域にも属さなかった（spot-registry 要件 9.6）
        assertThat(extentRequests).hasSize(1);
        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 現在地が返らないまま10秒たつと打ち切りその後に返っても範囲は変わらない() {
        holdGeolocation();
        preparePage();
        // 時計を止めておき、10 秒を runFor だけで進める（実時間の経過やアサーションの待ちで打ち切りが起きないように）
        page.clock().install(new Clock.InstallOptions().setTime(CLOCK_START));
        page.clock().pauseAt(CLOCK_START + 1_000);

        Locator map = openMap("/spots/new", "spot-form-map");
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "locating");
        assertThat(geolocationRequestCount()).isEqualTo(1);

        // 10 秒の手前ではまだ待っている
        page.clock().runFor(9_000);
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "locating");

        // 地図を表示してから 10 秒で打ち切る（spot-registry 要件 9.5）
        page.clock().runFor(1_000);
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "timed-out");
        Extent before = mapBounds("spot-form-map");
        assertShowsJapan(before);

        // その後に現在地が返っても、範囲を変えない（返した時点で使われれば、同期的に resolving になる）
        deliverGeolocation(YOKOHAMA_LATITUDE, YOKOHAMA_LONGITUDE);
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "timed-out");
        assertThat(mapBounds("spot-form-map")).isEqualTo(before);
        assertThat(extentRequests).isEmpty();
        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 現在地が返る前に地図をクリックすると取り消しその後に返っても範囲は変わらない() {
        holdGeolocation();
        preparePage();

        Locator map = openMap("/spots", "spot-list-map");
        PlaywrightAssertions.assertThat(map).hasAttribute("data-marker-count", "0");
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "locating");

        // 現在地を取得する前に地図を操作する（spot-registry 要件 9.7）
        map.click();
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "cancelled");
        Extent before = mapBounds("spot-list-map");
        assertShowsJapan(before);

        // その後に現在地が返っても、範囲を変えない
        deliverGeolocation(YOKOHAMA_LATITUDE, YOKOHAMA_LONGITUDE);
        PlaywrightAssertions.assertThat(map).hasAttribute(STATE, "cancelled");
        assertThat(mapBounds("spot-list-map")).isEqualTo(before);
        assertThat(extentRequests).isEmpty();
        assertThat(blockedRequests()).isEmpty();
    }

    @Test
    void 釣り場が1件以上の一覧と編集の画面では現在地を求めず状態の属性も付かない() {
        SpotId id = manageSpots.register(new SpotDraft(
                "E2E の磯 初期範囲", new Coordinates(33.6, 130.4), SpotType.ROCKY, List.of(270), null, true, null));
        holdGeolocation();
        preparePage();

        // 1件以上の一覧（spot-registry 要件 9.8、4.2）
        Locator listMap = openMap("/spots", "spot-list-map");
        PlaywrightAssertions.assertThat(listMap).hasAttribute("data-marker-count", "1");
        PlaywrightAssertions.assertThat(listMap).not().hasAttribute(STATE, Pattern.compile(".*"));
        assertThat(geolocationRequestCount()).isZero();

        // 編集の画面（spot-registry 要件 9.8、5.1）
        Locator formMap = openMap("/spots/" + id.value() + "/edit", "spot-form-map");
        PlaywrightAssertions.assertThat(formMap).hasAttribute("data-has-marker", "true");
        PlaywrightAssertions.assertThat(formMap).not().hasAttribute(STATE, Pattern.compile(".*"));
        assertThat(geolocationRequestCount()).isZero();

        assertThat(extentRequests).isEmpty();
        assertThat(blockedRequests()).isEmpty();
    }

    /// 現在地の文脈を作り直した後の画面に、地図の捕捉と区域の問い合わせの記録を付ける。画面を開く前に呼ぶ。
    private void preparePage() {
        page.addInitScript(CAPTURE_LEAFLET_MAPS);
        page.onRequest((Request request) -> {
            if ("POST".equals(request.method()) && request.url().endsWith("/spots/initial-map-extent")) {
                extentRequests.add(request.url());
            }
        });
    }

    /// 画面を開き、地図の初期化が終わるのを待つ。
    private Locator openMap(String path, String mapId) {
        open(path);
        Locator map = page.locator("#" + mapId + "[data-map-ready=\"true\"]");
        map.waitFor();
        return map;
    }

    /// 地図の今の表示範囲。
    private Extent mapBounds(String mapId) {
        @SuppressWarnings("unchecked")
        Map<String, Object> bounds = (Map<String, Object>) page.evaluate("""
                (id) => {
                  const map = window.__e2eMaps.find((m) => m.getContainer().id === id);
                  const b = map.getBounds();
                  return { south: b.getSouth(), west: b.getWest(), north: b.getNorth(), east: b.getEast() };
                }
                """, mapId);
        return new Extent(
                number(bounds.get("south")),
                number(bounds.get("west")),
                number(bounds.get("north")),
                number(bounds.get("east")));
    }

    private static double number(Object value) {
        return ((Number) value).doubleValue();
    }

    /// 地図が神奈川県の全体を収め、日本全体より狭い範囲を写していることを確かめる（spot-registry 要件 9.3）。
    private void assertShowsKanagawa(String mapId) {
        // fitBounds の移動が終わるまで待つ（ズームの動きがあれば、終わってから表示範囲が決まる）
        page.waitForFunction("""
                (id) => {
                  const map = window.__e2eMaps.find((m) => m.getContainer().id === id);
                  return map.getBounds().contains([[35.117, 138.900], [35.654, 139.787]])
                      && map.getBounds().getNorth() - map.getBounds().getSouth() < 26;
                }
                """, mapId);
        Extent bounds = mapBounds(mapId);
        assertThat(bounds.contains(KANAGAWA))
                .as("%s が神奈川県 %s を収める", bounds, KANAGAWA)
                .isTrue();
        assertThat(bounds.north() - bounds.south()).isLessThan(JAPAN.north() - JAPAN.south());
        assertThat(bounds.east() - bounds.west()).isLessThan(JAPAN.east() - JAPAN.west());
        assertThat(bounds.contains(JAPAN)).isFalse();
    }

    /// 地図が日本全体を写したままであることを確かめる（spot-registry 要件 9.2、9.4〜9.7）。
    private static void assertShowsJapan(Extent bounds) {
        assertThat(bounds.contains(JAPAN)).as("%s が日本全体 %s を収める", bounds, JAPAN).isTrue();
    }

    /// 地図の範囲（度）。
    private record Extent(double south, double west, double north, double east) {

        boolean contains(Extent other) {
            return south <= other.south && west <= other.west && north >= other.north && east >= other.east;
        }
    }
}
