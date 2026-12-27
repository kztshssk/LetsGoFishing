package com.letsgofishing.spots.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.core.config.CoreConfig;
import com.letsgofishing.spots.DuplicateSpotNameException;
import com.letsgofishing.spots.FindSpotsUseCase;
import com.letsgofishing.spots.ManageSpotsUseCase;
import com.letsgofishing.spots.SpotDraft;
import com.letsgofishing.spots.SpotId;
import com.letsgofishing.spots.SpotNotFoundException;
import com.letsgofishing.spots.SpotStorageException;
import com.letsgofishing.spots.SpotType;
import com.letsgofishing.spots.SpotView;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 新規・編集のフォームの表示、入力の検証、保存と保存の失敗の扱い。地図の動き（Leaflet）は E2E テストで確かめる。
 *
 * <p>根拠: spot-registry 要件 1.3〜1.8、2.1〜2.9、3.2、5.1〜5.4
 */
@WebMvcTest(SpotFormController.class)
@Import(CoreConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class SpotFormControllerTest {

    static final UUID ID_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    static final String BEARINGS_REQUIRED = "海側の方位を1つ以上指定してください";

    static final String BEARING_HELP = "岸から海へ向かう方向です。北を0°とし、時計回りに数えます（例: 南に開けた海岸は180°）";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    FindSpotsUseCase findSpots;

    @MockitoBean
    ManageSpotsUseCase manageSpots;

    @BeforeEach
    void 名前は既定で使える() {
        given(manageSpots.isNameAvailable(any(), any())).willReturn(true);
    }

    // --- 表示 ---

    @Test
    void 新規のフォームは種別の3つの選択肢と有効な比較対象と方位の説明を出す() {
        MvcTestResult result = mvc.get().uri("/spots/new").exchange();

        assertThat(result).hasStatusOk();
        String html = body(result);
        assertThat(html)
                .contains("action=\"/spots\"")
                .contains("method=\"post\"")
                .contains("<option value=\"BREAKWATER\">堤防</option>")
                .contains("<option value=\"ROCKY\">磯</option>")
                .contains("<option value=\"SURF\">サーフ</option>")
                .contains(BEARING_HELP)
                .contains("id=\"spot-form-map\"")
                .doesNotContain("class=\"spot-delete\"");
        assertThat(countOccurrences(html, "<option value=\"")).isEqualTo(3);
        assertThat(html)
                .containsPattern("<input type=\"checkbox\" id=\"comparisonTarget1\" name=\"comparisonTarget\""
                        + " value=\"true\" checked=\"checked\"");
    }

    @Test
    void 編集のフォームは現在の値を入れて編集の送信先と削除の操作を出す() {
        given(findSpots.findById(new SpotId(ID_A)))
                .willReturn(Optional.of(new SpotView(
                        new SpotId(ID_A),
                        "城ヶ島の磯",
                        new Coordinates(35.134567, 139.612345),
                        SpotType.ROCKY,
                        List.of(225),
                        "南西のうねりに注意",
                        false,
                        "QS")));

        MvcTestResult result = mvc.get().uri("/spots/{id}/edit", ID_A).exchange();

        assertThat(result).hasStatusOk();
        assertThat(body(result))
                .contains("action=\"/spots/" + ID_A + "\"")
                .contains("value=\"城ヶ島の磯\"")
                .contains("value=\"35.134567\"")
                .contains("value=\"139.612345\"")
                .contains("<option value=\"ROCKY\" selected=\"selected\">磯</option>")
                .contains("value=\"225\"")
                .contains(">南西のうねりに注意</textarea>")
                .contains("value=\"QS\"")
                .doesNotContain("checked=\"checked\"")
                .contains("hx-delete=\"/spots/" + ID_A + "\"")
                .contains("「城ヶ島の磯」を削除します。よろしいですか？");
    }

    // --- 地図（spots/spot-form-map.js。ブラウザの中の動きは E2E テストで確かめる） ---

    @Test
    void 新規のフォームではLeafletとフォームの地図を読み込み方位指定の操作と案内を置く() {
        MvcTestResult result = mvc.get().uri("/spots/new").exchange();

        assertThat(result).hasStatusOk();
        assertFormMapWired(body(result));
    }

    @Test
    void 編集のフォームでも現在の値から地図を作るスクリプトを読み込む() {
        given(findSpots.findById(new SpotId(ID_A))).willReturn(Optional.of(savedSpotA()));

        MvcTestResult result = mvc.get().uri("/spots/{id}/edit", ID_A).exchange();

        assertThat(result).hasStatusOk();
        // 地図は入力欄の値（35.1, 139.6, 225）からマーカーと矢印を戻す（spot-registry 要件 5.1）
        assertThat(body(result))
                .contains("value=\"35.1\"")
                .contains("value=\"139.6\"")
                .contains("value=\"225\"");
        assertFormMapWired(body(result));
    }

    @Test
    void 検証エラーの再表示でも地図を作るスクリプトを読み込む() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[0]", "400").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        // 再表示でも入力した位置と方位の欄の値から地図の状態を作る（spot-registry 要件 2.9）
        assertThat(body(result)).contains("value=\"35.1\"").contains("value=\"400\"");
        assertFormMapWired(body(result));
    }

    @Test
    void 新規の画面の地図だけに現在地を求める印を付ける() {
        given(findSpots.findById(new SpotId(ID_A))).willReturn(Optional.of(savedSpotA()));

        // 位置が未指定の新規の画面は地図の初期範囲で開く（spot-registry 要件 9.1）
        assertThat(body(mvc.get().uri("/spots/new").exchange()))
                .containsSubsequence("id=\"spot-form-map\"", "data-locate-current=\"true\"", "></div>");
        // 新規の検証エラーの再表示も新規の画面（位置があればスクリプトが位置で開く）
        assertThat(body(validPost("/spots", "seawardBearingsDeg[0]", "400").exchange()))
                .containsSubsequence("id=\"spot-form-map\"", "data-locate-current=\"true\"", "></div>");
        // 編集の画面では現在地を求めない（spot-registry 要件 9.8）
        assertThat(body(mvc.get().uri("/spots/{id}/edit", ID_A).exchange()))
                .containsSubsequence("id=\"spot-form-map\"", "data-locate-current=\"false\"", "></div>");
    }

    @Test
    void 方位の計算とフォームの地図のスクリプトを配信する() {
        String geo = staticText("/js/spots/geo.js");
        assertThat(geo)
                .contains("export function initialBearingDeg(from, to)")
                // 大圏の初期方位を整数に丸めて 0〜359 に収める（spot-registry 要件 3.1、3.4）
                .contains("Math.atan2(")
                .contains("Math.round(")
                .contains("% 360) + 360) % 360");

        String formMap = staticText("/js/spots/spot-form-map.js");
        assertThat(formMap)
                .contains("export function initSpotFormMap(")
                .contains("from \"/js/core/base-map.js\"")
                .contains("import { initialBearingDeg } from \"/js/spots/geo.js\"")
                // 方位の欄の管理は部品に任せ、その通知で欄ごとの矢印を描き直す（spot-registry 要件 3.3、3.10、3.15）
                .contains("import { initBearingInputs } from \"/js/spots/bearing-inputs.js\"")
                .contains("initBearingInputs(")
                // クリックで置き、ドラッグで動かす（spot-registry 要件 1.1、1.2）
                .contains("draggable: true")
                .contains("\"dragend\"")
                .contains("toFixed(6)")
                // 方位の矢印は回転させた DivIcon（spot-registry 要件 3.3）
                .contains("L.divIcon(")
                .contains("rotate(")
                // E2E テストのための地図の状態
                .contains("dataset.hasMarker")
                .contains("dataset.arrowDegs")
                .contains("dataset.picking")
                .doesNotContain("dataset.arrowDeg =")
                // 位置が未指定で印があるときだけ地図の初期範囲で開く（spot-registry 要件 9.1、9.8）
                .contains("import { applyInitialMapExtent } from \"/js/spots/initial-map-extent.js\"")
                .contains("dataset.locateCurrent === \"true\"")
                // 利用者の入力を HTML として解釈させない
                .doesNotContain("innerHTML")
                .doesNotContain("bindPopup");

        assertThat(staticText("/css/app.css")).contains(".bearing-arrow").contains(".bearing-row-controls");
    }

    @Test
    void 方位の増減の計算と方位の欄の部品のスクリプトを配信する() {
        String geo = staticText("/js/spots/geo.js");
        assertThat(geo)
                // 0〜359 の整数ならそれを、そうでなければ既定値を起点に増減し、0〜359 で一周させる（spot-registry 要件 3.13、3.14）
                .contains("export function stepBearingDeg(text, deltaDeg, defaultDeg)")
                .contains("% 360) + 360) % 360");

        String bearingInputs = staticText("/js/spots/bearing-inputs.js");
        assertThat(bearingInputs)
                .contains("export function initBearingInputs(group, { onChange })")
                .contains("import { stepBearingDeg } from \"/js/spots/geo.js\"")
                // まとまりの要素から既定値・上限の数・ラベルの文言を読む（spot-registry 要件 3.8、3.9、3.12）
                .contains("dataset.defaultBearingDeg")
                .contains("dataset.maxCount")
                .contains("dataset.rowLabel")
                .contains("dataset.decreaseLabel")
                .contains("dataset.increaseLabel")
                .contains("dataset.pickLabel")
                .contains("dataset.removeLabel")
                // 行の追加はひな形の写し、削除と増減はボタンで行う（spot-registry 要件 3.8、3.10、3.13）
                .contains("[data-bearing-row-template]")
                .contains("[data-bearing-add]")
                .contains("[data-bearing-remove]")
                .contains("[data-bearing-step]")
                // 欄の名前と id を 0 からの連続した添字に振り直す
                .contains("`seawardBearingsDeg[${index}]`")
                .contains("`seawardBearingsDeg${index}`")
                // 件数で追加（上限で無効）と削除（1つで無効）のボタンを決める（spot-registry 要件 3.9、3.11）
                .contains(".disabled = ")
                .contains("onChange()")
                .contains("rows()")
                // 利用者の入力を HTML として解釈させない
                .doesNotContain("innerHTML");
    }

    private void assertFormMapWired(String html) {
        assertThat(html)
                .containsSubsequence(
                        "id=\"spot-form-map\"",
                        // 地図のスクリプトは方位のまとまりの行ごとの欄と地図での指定のボタンを使う（spot-registry 要件 3.4、3.15）
                        "data-bearing-group=\"seaward-bearings\"",
                        "data-pick-guidance=\"bearing-pick-guidance\"",
                        "data-picking-hint=\"bearing-picking-hint\"",
                        "id=\"bearing-pick-guidance\"",
                        "hidden",
                        ">先に地図で位置を指定してください</p>",
                        "id=\"bearing-picking-hint\"",
                        "hidden",
                        ">地図上の海側の地点をクリックしてください。もう一度ボタンを押すと取り消します。</p>",
                        "</footer>",
                        "<link rel=\"stylesheet\" href=\"/webjars/leaflet/",
                        "/dist/leaflet.css\"",
                        "<script src=\"/webjars/leaflet/",
                        "/dist/leaflet.js\"></script>",
                        "<script type=\"module\">",
                        "import { initSpotFormMap } from \"/js/spots/spot-form-map.js\";",
                        "initSpotFormMap(document.getElementById(\"spot-form-map\"));",
                        "</script>",
                        "</body>");
        // 全体で1つの「地図で方位を指定」のボタンと、1つの方位の欄への参照は置かない（行ごとのボタンに替えた）
        assertThat(html)
                .doesNotContain("id=\"bearing-pick\"")
                .doesNotContain("data-pick-button=")
                .doesNotContain("data-bearing-input=")
                .doesNotContain(">地図で方位を指定</button>");
    }

    private String staticText(String uri) {
        MvcTestResult result = mvc.get().uri(uri).exchange();
        assertThat(result).hasStatusOk();
        return body(result);
    }

    @Test
    void 存在しない釣り場の編集は見つからない旨と一覧への導線を404で出す() {
        given(findSpots.findById(new SpotId(ID_A))).willReturn(Optional.empty());

        MvcTestResult result = mvc.get().uri("/spots/{id}/edit", ID_A).exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(result)).contains("釣り場が見つかりません").contains("href=\"/spots\"");
    }

    @Test
    void 識別子が読めない編集も404で見つからない旨を出す() {
        MvcTestResult result = mvc.get().uri("/spots/not-a-uuid/edit").exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(result)).contains("釣り場が見つかりません").contains("href=\"/spots\"");
    }

    // --- 入力の検証 ---

    @Test
    void 複数の項目の誤りをすべて422で示し入力した値を残す() {
        MvcTestResult result = post("/spots")
                .param("name", "　 ")
                .param("latitude", "")
                .param("longitude", "")
                .param("type", "")
                .param("seawardBearingsDeg[0]", "400")
                .param("memo", "あ".repeat(1001))
                .param("tideStationCode", "a-")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("名前を入力してください")
                .contains("地図で位置を指定してください")
                .contains("種別を選んでください")
                .contains("海側の方位は0〜359の整数で入力してください")
                .contains("メモは1000文字以内で入力してください")
                .contains("観測地点コードは英数字2文字で入力してください")
                .contains("value=\"400\"")
                .contains(">" + "あ".repeat(1001) + "</textarea>")
                .contains("value=\"a-\"");
        verify(manageSpots, never()).register(any());
        // 名前が未入力なら重複を問い合わせない
        verify(manageSpots, never()).isNameAvailable(any(), any());
    }

    @Test
    void 位置が両方ないときのエラーは地図の近くに1つだけ出す() {
        MvcTestResult result =
                validPost("/spots", "latitude", "", "longitude", "").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        // エラーの文言は1回だけ（方位指定の案内「先に地図で位置を指定してください」は別の文言として数えない）
        assertThat(countOccurrences(html, ">地図で位置を指定してください<")).isEqualTo(1);
        assertThat(html).containsSubsequence("id=\"spot-form-map\"", "id=\"location-errors\"", "地図で位置を指定してください");
    }

    @Test
    void 整数でない方位は方位欄のエラーにして入力した値を残す() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[0]", "12.5").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("海側の方位は0〜359の整数で入力してください")
                .contains("value=\"12.5\"")
                .contains("value=\"35.1\"")
                .contains("value=\"139.6\"");
    }

    @Test
    void 種別にない値は種別欄のエラーにする() {
        MvcTestResult result = validPost("/spots", "type", "boat").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result)).contains("種別を選んでください");
    }

    @Test
    void 日本周辺の外の緯度は範囲外のエラーにする() {
        MvcTestResult result = validPost("/spots", "latitude", "19.9").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("日本周辺（緯度20〜46度、経度122〜154度）の位置を指定してください")
                .contains("value=\"19.9\"");
    }

    @Test
    void 数値でない経度は位置のエラーにして入力した値を残す() {
        MvcTestResult result = validPost("/spots", "longitude", "abc").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result)).contains("位置は数値で指定してください").contains("value=\"abc\"");
    }

    @Test
    void 名前の重複とほかの項目の誤りを同時に422で示す() {
        given(manageSpots.isNameAvailable("相模湾の堤防", null)).willReturn(false);

        MvcTestResult result = validPost("/spots", "name", "　相模湾の堤防 ", "seawardBearingsDeg[0]", "-1")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("同じ名前の釣り場がすでにあります")
                .contains("海側の方位は0〜359の整数で入力してください")
                .contains("value=\"相模湾の堤防\"");
        verify(manageSpots).isNameAvailable("相模湾の堤防", null);
    }

    @Test
    void 編集の検証エラーでは自分自身を除いて重複を問い合わせ編集の送信先で再表示する() {
        given(findSpots.findById(new SpotId(ID_A)))
                .willReturn(Optional.of(new SpotView(
                        new SpotId(ID_A),
                        "城ヶ島の磯",
                        new Coordinates(35.1, 139.6),
                        SpotType.ROCKY,
                        List.of(225),
                        null,
                        true,
                        null)));
        given(manageSpots.isNameAvailable(eq("城ヶ島の磯"), eq(new SpotId(ID_A)))).willReturn(true);

        MvcTestResult result = validPost("/spots/" + ID_A, "name", "城ヶ島の磯", "seawardBearingsDeg[0]", "360")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("action=\"/spots/" + ID_A + "\"")
                .contains("海側の方位は0〜359の整数で入力してください")
                .doesNotContain("同じ名前の釣り場がすでにあります")
                .contains("hx-delete=\"/spots/" + ID_A + "\"");
        verify(manageSpots).isNameAvailable("城ヶ島の磯", new SpotId(ID_A));
        verify(manageSpots, never()).revise(any(), any());
    }

    @Test
    void 名前は絵文字を含めコードポイントで50文字まで受け付け51文字はエラーにする() {
        String emoji = "🐟"; // 魚の絵文字（UTF-16 では2単位）

        MvcTestResult ok = validPost("/spots", "name", emoji.repeat(50), "seawardBearingsDeg[0]", "x")
                .exchange();
        MvcTestResult tooLong = validPost("/spots", "name", emoji.repeat(51), "seawardBearingsDeg[0]", "x")
                .exchange();

        assertThat(body(ok)).doesNotContain("名前は50文字以内で入力してください");
        assertThat(body(tooLong)).contains("名前は50文字以内で入力してください");
    }

    @Test
    void 名前の前後の全角スペースを除いてから文字数を数える() {
        MvcTestResult result = validPost("/spots", "name", "　" + "あ".repeat(50) + "　", "seawardBearingsDeg[0]", "x")
                .exchange();

        assertThat(body(result)).doesNotContain("名前は50文字以内で入力してください").contains("value=\"" + "あ".repeat(50) + "\"");
        verify(manageSpots).isNameAvailable("あ".repeat(50), null);
    }

    @Test
    void 観測地点コードの前後の空白を除いて形式を確かめ空白だけなら未入力にする() {
        MvcTestResult trimmed = validPost("/spots", "tideStationCode", "　qs ", "seawardBearingsDeg[0]", "x")
                .exchange();
        MvcTestResult blank = validPost("/spots", "tideStationCode", "　", "seawardBearingsDeg[0]", "x")
                .exchange();

        assertThat(body(trimmed)).doesNotContain("観測地点コードは英数字2文字で入力してください").contains("value=\"qs\"");
        assertThat(body(blank)).doesNotContain("観測地点コードは英数字2文字で入力してください");
    }

    @Test
    void メモは1000文字まで受け付ける() {
        MvcTestResult result = validPost("/spots", "memo", "あ".repeat(1000), "seawardBearingsDeg[0]", "x")
                .exchange();

        assertThat(body(result)).doesNotContain("メモは1000文字以内で入力してください");
    }

    @Test
    void チェックを外した比較対象は再表示でも外れたままにする() {
        MvcTestResult result = post("/spots")
                .param("name", "相模湾の堤防")
                .param("latitude", "35.1")
                .param("longitude", "139.6")
                .param("type", "BREAKWATER")
                .param("seawardBearingsDeg[0]", "x")
                .param("_comparisonTarget", "on")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result)).doesNotContain("checked=\"checked\"");
    }

    // --- 海側の方位（複数） ---

    @Test
    void 新規のフォームは180の方位の欄を1つだけ出し既定値と上限の数をまとまりに書く() {
        String html = body(mvc.get().uri("/spots/new").exchange());

        // 新規の画面は 180 の欄が 1 つ（spot-registry 要件 3.7）
        assertThat(countOccurrences(html, "name=\"seawardBearingsDeg[")).isEqualTo(1);
        assertThat(html)
                .containsPattern(bearingInput(0, "180"))
                .containsSubsequence(
                        "id=\"seaward-bearings\"", "data-default-bearing-deg=\"180\"", "data-max-count=\"4\"");
    }

    @Test
    void 編集のフォームは値の小さい順のすべての方位の欄を出す() {
        given(findSpots.findById(new SpotId(ID_A)))
                .willReturn(Optional.of(new SpotView(
                        new SpotId(ID_A),
                        "城ヶ島の磯",
                        new Coordinates(35.1, 139.6),
                        SpotType.ROCKY,
                        List.of(90, 180, 270),
                        null,
                        true,
                        null)));

        String html = body(mvc.get().uri("/spots/{id}/edit", ID_A).exchange());

        // 編集の画面にすべての方位が値の小さい順に戻る（spot-registry 要件 5.1）
        assertThat(countOccurrences(html, "name=\"seawardBearingsDeg[")).isEqualTo(3);
        assertThat(html)
                .containsPattern(bearingInput(0, "90"))
                .containsPattern(bearingInput(1, "180"))
                .containsPattern(bearingInput(2, "270"));
    }

    @Test
    void 方位の欄ごとに番号付きの見出しと操作のボタンを隠して置く() {
        given(findSpots.findById(new SpotId(ID_A)))
                .willReturn(Optional.of(new SpotView(
                        new SpotId(ID_A),
                        "城ヶ島の磯",
                        new Coordinates(35.1, 139.6),
                        SpotType.ROCKY,
                        List.of(90, 270),
                        null,
                        true,
                        null)));

        String html = body(mvc.get().uri("/spots/{id}/edit", ID_A).exchange());

        // 欄ごとに、見出し（入力欄の名前）、増減の4つ（入力欄の両側）、地図での指定、削除のボタン（spot-registry 要件 3.12、3.15）
        for (int i = 0; i < 2; i++) {
            int n = i + 1;
            assertThat(html)
                    .containsSubsequence(
                            "<label class=\"bearing-row-label\" for=\"seawardBearingsDeg" + i + "\">方位 " + n
                                    + "</label>",
                            stepButton(-45, "方位 " + n + " を 45° 減らす", "▼▼"),
                            stepButton(-5, "方位 " + n + " を 5° 減らす", "▼"),
                            "id=\"seawardBearingsDeg" + i + "\"",
                            stepButton(5, "方位 " + n + " を 5° 増やす", "▲"),
                            stepButton(45, "方位 " + n + " を 45° 増やす", "▲▲"),
                            "<button type=\"button\" class=\"bearing-row-pick\" data-bearing-pick aria-pressed=\"false\""
                                    + " aria-label=\"方位 " + n + " を地図で指定\" hidden>地図で指定</button>",
                            "<button type=\"button\" class=\"bearing-row-remove\" data-bearing-remove"
                                    + " aria-label=\"方位 " + n + " を削除\" hidden>削除</button>");
        }
        // 行のひな形（template）より前の、サーバーが描いた行だけを数える
        String rows = html.substring(0, html.indexOf("<template data-bearing-row-template>"));
        assertThat(countOccurrences(rows, "data-bearing-step=\"")).isEqualTo(8);
        assertThat(countOccurrences(rows, "data-bearing-pick ")).isEqualTo(2);
        assertThat(countOccurrences(rows, "data-bearing-remove ")).isEqualTo(2);
    }

    @Test
    void 方位のまとまりに追加のボタンと値を空けた行のひな形と番号を振り直すための文言を置く() {
        String html = body(mvc.get().uri("/spots/new").exchange());

        // 追加の値（180）と上限（4）、見出しと aria-label の文言（{0} は方位の番号、{1} は増減の角度）をまとまりに書く（spot-registry 要件 3.8、3.9）
        assertThat(html)
                .containsSubsequence(
                        "id=\"seaward-bearings\"",
                        "data-default-bearing-deg=\"180\"",
                        "data-max-count=\"4\"",
                        "data-row-label=\"方位 {0}\"",
                        "data-decrease-label=\"方位 {0} を {1}° 減らす\"",
                        "data-increase-label=\"方位 {0} を {1}° 増やす\"",
                        "data-pick-label=\"方位 {0} を地図で指定\"",
                        "data-remove-label=\"方位 {0} を削除\"",
                        "<div class=\"bearing-rows\" data-bearing-rows>",
                        "name=\"seawardBearingsDeg[0]\"",
                        "<button type=\"button\" class=\"bearing-add\" data-bearing-add hidden>方位を追加</button>",
                        "<template data-bearing-row-template>",
                        "</template>",
                        "</fieldset>");
        String template =
                html.substring(html.indexOf("<template data-bearing-row-template>"), html.indexOf("</template>"));
        // ひな形の行は値も名前も空け、追加するときにスクリプトが既定値と添字と番号を入れる
        assertThat(template)
                .contains("<label class=\"bearing-row-label\"></label>")
                .contains("<input type=\"text\" inputmode=\"numeric\" aria-describedby=\"seawardBearingsDeg-help\">")
                .doesNotContain("name=")
                .doesNotContain("value=")
                .contains("data-bearing-pick")
                .contains("data-bearing-remove");
        assertThat(countOccurrences(template, "data-bearing-step=\"")).isEqualTo(4);
        // ひな形の中の欄は送られないので、新規の画面の送る欄は1つのまま
        assertThat(countOccurrences(html, "name=\"seawardBearingsDeg[")).isEqualTo(1);
    }

    /** 方位の増減のボタン。記号は見た目だけで、読み上げは番号付きの aria-label で伝える。 */
    private static String stepButton(int step, String label, String symbol) {
        return "<button type=\"button\" class=\"bearing-row-step\" data-bearing-step=\"" + step + "\" aria-label=\""
                + label + "\" hidden>" + symbol + "</button>";
    }

    @Test
    void 二つ目の方位だけが整数でないときはその欄にだけエラーを出しほかの欄の値も残す() {
        MvcTestResult result = validPost("/spots", "seawardBearingsDeg[0]", "90", "seawardBearingsDeg[1]", "abc")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        // 末尾の欄の型の不一致でも、その欄が入力した値のまま描かれる（spot-registry 要件 2.6、2.9）
        assertThat(html)
                .containsPattern(bearingInput(0, "90"))
                .containsPattern(invalidBearingInput(1, "abc"))
                .containsSubsequence("name=\"seawardBearingsDeg[1]\"", "海側の方位は0〜359の整数で入力してください", "</fieldset>");
        assertThat(countOccurrences(html, ">海側の方位は0〜359の整数で入力してください<")).isEqualTo(1);
        assertThat(countOccurrences(html, "field-invalid")).isEqualTo(1);
        assertThat(html).doesNotContain(BEARINGS_REQUIRED);
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 二つ目の方位だけが範囲の外のときはその欄にだけエラーを出しほかの欄の値も残す() {
        MvcTestResult result = validPost("/spots", "seawardBearingsDeg[0]", "90", "seawardBearingsDeg[1]", "360")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        assertThat(html)
                .containsPattern(bearingInput(0, "90"))
                .containsPattern(invalidBearingInput(1, "360"))
                .containsSubsequence("name=\"seawardBearingsDeg[1]\"", "海側の方位は0〜359の整数で入力してください", "</fieldset>");
        assertThat(countOccurrences(html, ">海側の方位は0〜359の整数で入力してください<")).isEqualTo(1);
        assertThat(countOccurrences(html, "field-invalid")).isEqualTo(1);
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 唯一の方位が整数でないときはその欄のエラーだけを出し方位を求めるエラーは出さない() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[0]", "abc").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        // 入力した方位は1つあるので、まとまりのエラー（spot-registry 要件 2.11）ではなく欄のエラー（spot-registry 要件 2.6）にする
        assertThat(html).containsPattern(invalidBearingInput(0, "abc")).doesNotContain(BEARINGS_REQUIRED);
        assertThat(countOccurrences(html, ">海側の方位は0〜359の整数で入力してください<")).isEqualTo(1);
    }

    @Test
    void 方位がないときはまとまりの先頭に方位を求めるエラーを出す() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[0]", null).exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        // spot-registry 要件 2.11
        assertThat(body(result)).containsSubsequence("id=\"seaward-bearings\"", BEARINGS_REQUIRED, "</fieldset>");
        assertThat(countOccurrences(body(result), ">" + BEARINGS_REQUIRED + "<"))
                .isEqualTo(1);
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 方位が五つのときはまとまりの先頭に四つまでのエラーを出し五つの欄を残す() {
        MvcTestResult result = validPost(
                        "/spots",
                        "seawardBearingsDeg[0]",
                        "0",
                        "seawardBearingsDeg[1]",
                        "90",
                        "seawardBearingsDeg[2]",
                        "180",
                        "seawardBearingsDeg[3]",
                        "270",
                        "seawardBearingsDeg[4]",
                        "300")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        // spot-registry 要件 2.12
        assertGroupError(html, "海側の方位は4つまで指定できます");
        assertThat(countOccurrences(html, "name=\"seawardBearingsDeg[")).isEqualTo(5);
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 同じ値の方位が二つあるときはまとまりの先頭に重複のエラーを出し二つの欄を残す() {
        MvcTestResult result = validPost("/spots", "seawardBearingsDeg[0]", "90", "seawardBearingsDeg[1]", "90")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        String html = body(result);
        // spot-registry 要件 2.13、2.9
        assertGroupError(html, "同じ値の海側の方位があります");
        assertThat(html).containsPattern(bearingInput(0, "90")).containsPattern(bearingInput(1, "90"));
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 近い値の方位は送られた順のまま保存の入力にする() {
        MvcTestResult result = validPost("/spots", "seawardBearingsDeg[0]", "95", "seawardBearingsDeg[1]", "85")
                .exchange();

        // 値の異なる方位は近くても受け付ける（spot-registry 要件 2.14）。値の小さい順に並べるのはドメイン
        assertThat(result).hasStatus(HttpStatus.SEE_OTHER);
        ArgumentCaptor<SpotDraft> draft = ArgumentCaptor.forClass(SpotDraft.class);
        verify(manageSpots).register(draft.capture());
        assertThat(draft.getValue().seawardBearingsDeg()).containsExactly(95, 85);
    }

    @Test
    void 画面から送れない大きな添字の方位は共通レイアウトの400にする() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[256]", "1").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result)).contains("</footer>");
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 画面から送れないintに収まらない添字の方位も共通レイアウトの400にする() {
        MvcTestResult result =
                validPost("/spots", "seawardBearingsDeg[99999999999]", "1").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result)).contains("</footer>");
        verify(manageSpots, never()).register(any());
    }

    @Test
    void 画面から送れない数でない添字の方位も共通レイアウトの400にする() {
        MvcTestResult result = validPost("/spots", "seawardBearingsDeg[x]", "1").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(body(result)).contains("</footer>");
        verify(manageSpots, never()).register(any());
    }

    /** まとまりのエラーは方位のまとまりの先頭（最初の欄より前）に1回だけ出す。 */
    private static void assertGroupError(String html, String message) {
        assertThat(html).containsSubsequence("id=\"seaward-bearings\"", message, "name=\"seawardBearingsDeg[");
        assertThat(countOccurrences(html, ">" + message + "<")).isEqualTo(1);
    }

    /** index 番目の方位の欄（エラーなし）が value を持つことを表す正規表現。 */
    private static String bearingInput(int index, String value) {
        return "<input (?![^>]*field-invalid)" + bearingInputAttributes(index, value);
    }

    /** index 番目の方位の欄（エラーあり）が value を持つことを表す正規表現。 */
    private static String invalidBearingInput(int index, String value) {
        return "<input (?=[^>]*field-invalid)" + bearingInputAttributes(index, value);
    }

    private static String bearingInputAttributes(int index, String value) {
        return "[^>]*id=\"seawardBearingsDeg" + index + "\"[^>]*name=\"seawardBearingsDeg\\[" + index
                + "\\]\"[^>]*value=\"" + Pattern.quote(value) + "\"";
    }

    // --- 保存 ---

    @Test
    void 登録に成功したら一覧へ303で相対リダイレクトしメモをそのまま渡す() {
        MvcTestResult result = validPost(
                        "/spots", "name", " 相模湾の堤防　", "memo", "  朝マズメ\n南風に注意  ", "tideStationCode", " qs ")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.SEE_OTHER).hasHeader("Location", "/spots");
        verify(manageSpots)
                .register(new SpotDraft(
                        "相模湾の堤防",
                        new Coordinates(35.1, 139.6),
                        SpotType.BREAKWATER,
                        List.of(180),
                        "  朝マズメ\n南風に注意  ",
                        true,
                        "qs"));
    }

    @Test
    void 編集に成功したら対象の識別子で更新し一覧へ303でリダイレクトする() {
        MvcTestResult result =
                validPost("/spots/" + ID_A, "tideStationCode", "QS").exchange();

        assertThat(result).hasStatus(HttpStatus.SEE_OTHER).hasHeader("Location", "/spots");
        verify(manageSpots)
                .revise(
                        new SpotId(ID_A),
                        new SpotDraft(
                                "相模湾の堤防",
                                new Coordinates(35.1, 139.6),
                                SpotType.BREAKWATER,
                                List.of(180),
                                null,
                                true,
                                "QS"));
    }

    @Test
    void 観測地点コードを空欄にした編集は上書きの解除として渡す() {
        MvcTestResult result =
                validPost("/spots/" + ID_A, "tideStationCode", "　").exchange();

        assertThat(result).hasStatus(HttpStatus.SEE_OTHER);
        ArgumentCaptor<SpotDraft> draft = ArgumentCaptor.forClass(SpotDraft.class);
        verify(manageSpots).revise(eq(new SpotId(ID_A)), draft.capture());
        assertThat(draft.getValue().tideStationCode()).isNull();
    }

    @Test
    void 保存のときの重複は名前欄のエラーとして入力した値を保ったまま422で再表示する() {
        given(manageSpots.register(any())).willThrow(new DuplicateSpotNameException("相模湾の堤防"));

        MvcTestResult result = validPost("/spots", "memo", "南風に注意").exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("action=\"/spots\"")
                .contains("同じ名前の釣り場がすでにあります")
                .contains("value=\"相模湾の堤防\"")
                .contains("value=\"35.1\"")
                .contains("value=\"139.6\"")
                .contains("value=\"180\"")
                .contains(">南風に注意</textarea>")
                .doesNotContain("保存できませんでした");
    }

    @Test
    void 編集の保存のときの重複は編集の送信先と削除の操作を保って422で再表示する() {
        given(findSpots.findById(new SpotId(ID_A))).willReturn(Optional.of(savedSpotA()));
        willThrow(new DuplicateSpotNameException("相模湾の堤防")).given(manageSpots).revise(eq(new SpotId(ID_A)), any());

        MvcTestResult result = validPost("/spots/" + ID_A).exchange();

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(body(result))
                .contains("action=\"/spots/" + ID_A + "\"")
                .contains("同じ名前の釣り場がすでにあります")
                .contains("value=\"相模湾の堤防\"")
                .contains("「城ヶ島の磯」を削除します。よろしいですか？");
    }

    @Test
    void 保存先の障害はERRORを1回記録し保存できなかった旨と入力値を503で再表示する(CapturedOutput output) {
        String memo = "秘密のポイントは赤灯台の先";
        given(manageSpots.register(any()))
                .willThrow(new SpotStorageException("failed to save spot", new IllegalStateException("db down")));

        MvcTestResult result =
                validPost("/spots", "memo", memo, "tideStationCode", "QS").exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(body(result))
                .contains("保存できませんでした。時間をおいて再度お試しください。")
                .contains("action=\"/spots\"")
                .contains("value=\"相模湾の堤防\"")
                .contains("value=\"35.1\"")
                .contains("value=\"139.6\"")
                .contains("<option value=\"BREAKWATER\" selected=\"selected\">堤防</option>")
                .contains("value=\"180\"")
                .contains(">" + memo + "</textarea>")
                .contains("value=\"QS\"")
                .doesNotContain("入力に誤りがあります");
        String log = output.getAll();
        assertThat(log.split(Pattern.quote("SpotStorageException: failed to save spot"), -1))
                .hasSize(2);
        assertThat(log).contains("ERROR").doesNotContain(memo);
    }

    @Test
    void 編集の保存先の障害も入力値を保ったまま編集の送信先で503で再表示する() {
        willThrow(new SpotStorageException("failed to save spot", new IllegalStateException("db down")))
                .given(manageSpots)
                .revise(eq(new SpotId(ID_A)), any());

        MvcTestResult result = validPost("/spots/" + ID_A).exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(body(result))
                .contains("保存できませんでした。時間をおいて再度お試しください。")
                .contains("action=\"/spots/" + ID_A + "\"")
                .contains("value=\"相模湾の堤防\"");
    }

    @Test
    void 存在しない釣り場の編集の保存は見つからない旨を404で出す() {
        willThrow(new SpotNotFoundException(new SpotId(ID_A)))
                .given(manageSpots)
                .revise(eq(new SpotId(ID_A)), any());

        MvcTestResult result = validPost("/spots/" + ID_A).exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(result)).contains("釣り場が見つかりません").contains("href=\"/spots\"");
    }

    // --- 補助 ---

    private static SpotView savedSpotA() {
        return new SpotView(
                new SpotId(ID_A),
                "城ヶ島の磯",
                new Coordinates(35.1, 139.6),
                SpotType.ROCKY,
                List.of(225),
                null,
                true,
                null);
    }

    /** 正しい値をそろえた要求。overrides（項目名と値の組）で一部の項目を置き換えて誤りにする。値が null の項目は送らない。 */
    private MockMvcRequestBuilder validPost(String uri, @Nullable String... overrides) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("name", "相模湾の堤防");
        params.put("latitude", "35.1");
        params.put("longitude", "139.6");
        params.put("type", "BREAKWATER");
        params.put("seawardBearingsDeg[0]", "180");
        params.put("comparisonTarget", "true");
        params.put("_comparisonTarget", "on");
        for (int i = 0; i < overrides.length; i += 2) {
            String value = overrides[i + 1];
            if (value == null) {
                params.remove(overrides[i]);
            } else {
                params.put(overrides[i], value);
            }
        }
        MockMvcRequestBuilder builder = post(uri);
        params.forEach((name, value) -> builder.param(name, value));
        return builder;
    }

    private MockMvcRequestBuilder post(String uri) {
        return mvc.post().uri(uri);
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static int countOccurrences(String text, String part) {
        int count = 0;
        int from = 0;
        while ((from = text.indexOf(part, from)) >= 0) {
            count++;
            from += part.length();
        }
        return count;
    }
}
