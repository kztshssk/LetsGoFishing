package com.letsgofishing.e2e;

import com.letsgofishing.TestcontainersConfiguration;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.Geolocation;
import com.microsoft.playwright.options.ServiceWorkerPolicy;
import java.net.URI;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * E2E テストの土台（ADR-0017、steering の tech.md「テスト」）。
 *
 * <p>アプリをランダムポートと Testcontainers の PostgreSQL で起動し、ヘッドレスの Chromium で画面を開く。Playwright とブラウザはクラスごとに1つ、
 * BrowserContext と Page はテストごとに作る。
 *
 * <p>テストからネットワークに出ないように、ブラウザのすべての要求を差し止める。
 *
 * <ul>
 *   <li>テスト対象のアプリ（localhost）への要求はそのまま通す
 *   <li>OSM のタイル（{@value #OSM_TILE_HOST}）は、透明な 1x1 の PNG を返す
 *   <li>それ以外の外部への要求は中止し、{@link #blockedRequests()} に記録する
 * </ul>
 *
 * <p>テストの前に {@code spot} テーブルを空にする。
 *
 * <p>既定の文脈は現在地を許可しない。現在地を使うテストは、画面を開く前に {@link #grantGeolocation}、{@link #denyGeolocation}、
 * {@link #holdGeolocation} のどれかで文脈を作り直す。
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
public abstract class E2ETestBase {

    /** OSM のタイルサーバー。 */
    protected static final String OSM_TILE_HOST = "tile.openstreetmap.org";

    /** タイルの代わりに返す、透明な 1x1 の PNG。 */
    private static final byte[] TRANSPARENT_PNG = Base64.getDecoder()
            .decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=");

    /**
     * {@code navigator.geolocation} の差し替え（{@code %s} に {@code deny} か {@code hold} を入れる）。
     *
     * <ul>
     *   <li>{@code deny}: 現在地を求めると、すぐに（タイマーを使わずに）拒否のエラー（code 1）を返す。ブラウザの既定の振る舞いに頼らず、
     *       打ち切り（timed-out）と取り違えないようにする
     *   <li>{@code hold}: 現在地を求められても返さず、テストが {@code window.__e2eGeolocation.deliver} で返すまで待たせる
     * </ul>
     *
     * <p>{@code window.__e2eGeolocation.requestCount()} で、現在地を求められた回数を読める。
     */
    private static final String GEOLOCATION_STUB = """
            (() => {
              const mode = "%s";
              const waiting = [];
              let requests = 0;
              const geolocation = {
                getCurrentPosition(success, error) {
                  requests += 1;
                  if (mode === "deny") {
                    queueMicrotask(() => {
                      if (error) {
                        error({ code: 1, message: "User denied Geolocation",
                                PERMISSION_DENIED: 1, POSITION_UNAVAILABLE: 2, TIMEOUT: 3 });
                      }
                    });
                  } else {
                    waiting.push(success);
                  }
                },
                watchPosition() {
                  requests += 1;
                  return 0;
                },
                clearWatch() {},
              };
              Object.defineProperty(Navigator.prototype, "geolocation", {
                configurable: true,
                get: () => geolocation,
              });
              window.__e2eGeolocation = {
                requestCount: () => requests,
                deliver(latitude, longitude) {
                  const position = {
                    coords: { latitude, longitude, accuracy: 10, altitude: null,
                              altitudeAccuracy: null, heading: null, speed: null },
                    timestamp: Date.now(),
                  };
                  for (const success of waiting.splice(0)) {
                    success(position);
                  }
                },
              };
            })();
            """;

    /** テスト対象のアプリとして通すホスト。 */
    private static final Set<String> APP_HOSTS = Set.of("localhost", "127.0.0.1");

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private BrowserContext context;

    /** テストごとの画面。 */
    protected Page page;

    private final List<String> stubbedTileRequests = new CopyOnWriteArrayList<>();
    private final List<String> blockedRequests = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        if (playwright != null) {
            playwright.close();
            playwright = null;
        }
    }

    @BeforeEach
    void openPage() {
        jdbcTemplate.update("DELETE FROM spot");
        // 既定の文脈は現在地を許可しない（既存のテストの前提）
        replaceContext(new Browser.NewContextOptions(), null);
    }

    /**
     * 文脈を作り直す。差し止めの設定は同じものを付け直す。
     *
     * @param options 文脈の設定（Service Worker の禁止はここで足す）
     * @param initScript 画面のスクリプトより先に実行するスクリプト。なければ null
     */
    private void replaceContext(Browser.NewContextOptions options, String initScript) {
        closePage();
        // Service Worker が要求を横取りすると差し止めが効かないので、使わせない
        context = browser.newContext(options.setServiceWorkers(ServiceWorkerPolicy.BLOCK));
        context.route("**/*", this::handleRequest);
        if (initScript != null) {
            context.addInitScript(initScript);
        }
        page = context.newPage();
    }

    /**
     * 現在地の利用を許可し、指定した座標を返すブラウザの文脈に作り直す。画面を開く前に呼ぶ。
     *
     * <p>Playwright の文脈の {@code permissions} と {@code geolocation} で与えるので、ブラウザの Geolocation API がそのまま使われる。
     */
    protected void grantGeolocation(double latitude, double longitude) {
        replaceContext(
                new Browser.NewContextOptions()
                        .setPermissions(List.of("geolocation"))
                        .setGeolocation(new Geolocation(latitude, longitude)),
                null);
    }

    /** 現在地を求めると、すぐに拒否のエラーを返すブラウザの文脈に作り直す。画面を開く前に呼ぶ。 */
    protected void denyGeolocation() {
        replaceContext(new Browser.NewContextOptions(), GEOLOCATION_STUB.formatted("deny"));
    }

    /**
     * 現在地を求められても返さず、{@link #deliverGeolocation} を呼ぶまで待たせるブラウザの文脈に作り直す。画面を開く前に呼ぶ。
     */
    protected void holdGeolocation() {
        replaceContext(new Browser.NewContextOptions(), GEOLOCATION_STUB.formatted("hold"));
    }

    /** {@link #holdGeolocation} の文脈で、待たせている現在地の要求に指定した座標を返す。 */
    protected void deliverGeolocation(double latitude, double longitude) {
        page.evaluate(String.format(Locale.ROOT, "() => window.__e2eGeolocation.deliver(%s, %s)", latitude, longitude));
    }

    /** {@link #denyGeolocation} か {@link #holdGeolocation} の文脈で、画面が現在地を求めた回数。 */
    protected int geolocationRequestCount() {
        return ((Number) page.evaluate("() => window.__e2eGeolocation.requestCount()")).intValue();
    }

    @AfterEach
    void closePage() {
        if (context != null) {
            context.close();
            context = null;
            page = null;
        }
    }

    private void handleRequest(Route route) {
        String url = route.request().url();
        String host;
        try {
            host = URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            // 解釈できない URL も外への要求として扱い、黙って待たせずに記録して止める
            blockedRequests.add(url);
            route.abort();
            return;
        }
        if (host != null && APP_HOSTS.contains(host)) {
            route.resume();
        } else if (OSM_TILE_HOST.equals(host)) {
            stubbedTileRequests.add(url);
            route.fulfill(new Route.FulfillOptions()
                    .setStatus(200)
                    .setContentType("image/png")
                    .setBodyBytes(TRANSPARENT_PNG));
        } else {
            blockedRequests.add(url);
            route.abort();
        }
    }

    /** アプリの画面を開く。 */
    protected void open(String path) {
        page.navigate("http://localhost:" + port + path);
    }

    /** 差し止めて空の画像を返した OSM のタイルの要求。 */
    protected List<String> stubbedTileRequests() {
        return List.copyOf(stubbedTileRequests);
    }

    /** 差し止めて中止した、アプリと OSM のタイル以外への要求。 */
    protected List<String> blockedRequests() {
        return List.copyOf(blockedRequests);
    }
}
