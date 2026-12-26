// 登録・編集フォームの地図（spot-registry 要件 1.1、1.2、2.9、3.3〜3.5、3.10、3.15、5.1、9.1、9.8）。
// Leaflet 1.9.4（グローバルの L）を先に classic の <script> で読み込んでおき、このファイルは ES モジュールとして import する。
//
// 地図の状態は、緯度・経度・方位の入力欄の値から作る。新規、編集、検証エラーの再表示のどれでも、
// 欄に値があればマーカーと方位の欄ごとの矢印を元の位置と向きで描く。地図の操作は、逆に入力欄へ書き戻す。
// 方位の欄の追加・削除・増減は spots/bearing-inputs.js に任せ、その通知で矢印を描き直す（spot-registry 要件 3.3、3.10、3.15）。
// 位置が未指定で、地図の要素に data-locate-current="true" があるとき（新規の画面）だけ地図の初期範囲で開く。
// それ以外（編集の画面で位置が空のときを含む）は日本全体で開く（spot-registry 要件 9.1、9.8）。
//
// 状態（design.md「地図による方位の指定（ブラウザの中）」）:
// - 位置なし: 地図のクリックでマーカーを置く。方位指定を選ぶと位置の指定を案内し、方位は変えない
// - 位置あり: クリックかドラッグで位置を移す
// - 方位指定のモード: 対象の行（方位の欄）を持つ。地図のクリックで位置を動かさず、位置からクリックした地点への方位を
//   その行の欄にだけ入れてモードを抜ける。同じ行のボタンをもう一度押すと取り消し、別の行のボタンを押すと対象をその行に移す。
//   指定中の行が削除されたらモードを抜ける
//
// E2E テストのために、地図の要素へ状態を data-* 属性で出す:
// data-has-marker（"true"/"false"）、data-arrow-degs（正しい値の欄の角度を画面の並び順にカンマでつなぐ。なければ ""）、
// data-picking（指定中の行の番号。0 から。なければ ""）。行ごとの地図での指定のボタンは aria-pressed で指定中かを表す。
// 案内の要素は hidden 属性の有無で表示を表す。

import { createBaseMap, showJapan } from "/js/core/base-map.js";
import { initBearingInputs } from "/js/spots/bearing-inputs.js";
import { initialBearingDeg } from "/js/spots/geo.js";
import { applyInitialMapExtent } from "/js/spots/initial-map-extent.js";

/** 位置があるときの初期のズーム。 */
const SPOT_ZOOM = 13;

/** 方位の矢印のアイコンの一辺（px）。中心を釣り場の位置に合わせる。 */
const ARROW_SIZE = 96;

/** 入力欄の文字列を有限の数にする。空や数でないときは null。 */
function parseNumber(text) {
    const trimmed = text.trim();
    if (trimmed === "") {
        return null;
    }
    const value = Number(trimmed);
    return Number.isFinite(value) ? value : null;
}

/** 緯度・経度の欄から位置を読む。どちらかが数でないか、地球上の値でないときは null。 */
function readPosition(latitudeInput, longitudeInput) {
    const lat = parseNumber(latitudeInput.value);
    const lng = parseNumber(longitudeInput.value);
    if (lat === null || lng === null || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
        return null;
    }
    return { lat, lng };
}

/** 方位の欄から 0〜359 の整数を読む。それ以外は null（その欄の矢印を消す。spot-registry 要件 3.3）。 */
function readBearing(bearingInput) {
    const trimmed = bearingInput.value.trim();
    if (!/^\d{1,3}$/.test(trimmed)) {
        return null;
    }
    const value = Number(trimmed);
    return value <= 359 ? value : null;
}

/** 小数第6位までに丸めた文字列（35.1 は "35.1"、末尾の 0 は付けない）。 */
function formatCoordinate(value) {
    return String(Number(value.toFixed(6)));
}

/** 指定した角度に回した矢印のアイコン。中身は DOM で作り、HTML の文字列は使わない。 */
function arrowIcon(deg) {
    const needle = document.createElement("div");
    needle.className = "bearing-arrow-needle";
    needle.style.transform = `rotate(${deg}deg)`;
    return L.divIcon({
        className: "bearing-arrow",
        html: needle,
        iconSize: [ARROW_SIZE, ARROW_SIZE],
        iconAnchor: [ARROW_SIZE / 2, ARROW_SIZE / 2],
    });
}

/**
 * フォームの地図を作る。地図の要素の data-* 属性で、読み書きする入力欄と方位のまとまりと案内の要素の id を受け取る:
 * data-latitude-input、data-longitude-input、data-bearing-group、data-pick-guidance、data-picking-hint。
 * あわせて data-locate-current（"true" なら、位置が未指定のときに地図の初期範囲で開く）を読む。
 *
 * @param {HTMLElement} element 地図を置く要素
 * @returns {L.Map} 作った地図
 */
export function initSpotFormMap(element) {
    const byId = (name) => document.getElementById(element.dataset[name]);
    const latitudeInput = byId("latitudeInput");
    const longitudeInput = byId("longitudeInput");
    const bearingGroup = byId("bearingGroup");
    const pickGuidance = byId("pickGuidance");
    const pickingHint = byId("pickingHint");

    const map = createBaseMap(element);
    let marker = null;
    /** 描いている矢印。正しい値の欄の、画面の並び順。 */
    const arrows = [];
    /** 方位指定のモードの対象の行の欄。モードでなければ null。 */
    let pickingInput = null;
    /** 方位の欄の部品。地図ができてから下で初期化する。 */
    let bearings = null;

    function showMarkerAt(position) {
        if (marker === null) {
            marker = L.marker(position, { draggable: true });
            marker.on("dragend", () => {
                writePosition(marker.getLatLng());
                redrawArrows();
            });
            marker.addTo(map);
        } else {
            marker.setLatLng(position);
        }
        element.dataset.hasMarker = "true";
    }

    function removeMarker() {
        if (marker !== null) {
            marker.remove();
            marker = null;
        }
        element.dataset.hasMarker = "false";
    }

    /** 地図の位置を小数第6位までに丸めて緯度・経度の欄に入れ、マーカーをその値に合わせる（spot-registry 要件 1.1、1.2）。 */
    function writePosition(latlng) {
        const wrapped = latlng.wrap();
        latitudeInput.value = formatCoordinate(wrapped.lat);
        longitudeInput.value = formatCoordinate(wrapped.lng);
        showMarkerAt(readPosition(latitudeInput, longitudeInput));
        pickGuidance.hidden = true;
    }

    /**
     * 位置があるとき、方位の欄ごとに、値が 0〜359 の整数なら矢印を描く。値が正しくない欄の矢印だけを消す（spot-registry 要件 3.3）。
     * 矢印は正しい値の欄の並び順に使い回し、余った分を取り除く。
     */
    function redrawArrows() {
        const degs =
            marker === null
                ? []
                : bearings
                      .rows()
                      .map(({ input }) => readBearing(input))
                      .filter((deg) => deg !== null);
        degs.forEach((deg, index) => {
            if (index < arrows.length) {
                arrows[index].setLatLng(marker.getLatLng());
                arrows[index].setIcon(arrowIcon(deg));
            } else {
                arrows.push(
                    L.marker(marker.getLatLng(), {
                        icon: arrowIcon(deg),
                        interactive: false,
                        keyboard: false,
                        zIndexOffset: -1000,
                    }).addTo(map),
                );
            }
        });
        for (const arrow of arrows.splice(degs.length)) {
            arrow.remove();
        }
        element.dataset.arrowDegs = degs.join(",");
    }

    /**
     * 方位指定のモードの対象を input の行にする。null か、その行がもう画面にないときはモードを抜ける。
     * 地図の要素の data-picking に対象の行の番号を、行ごとの指定のボタンの aria-pressed に指定中かを出す。
     */
    function setPicking(input) {
        const rows = bearings.rows();
        const index = input === null ? -1 : rows.findIndex((row) => row.input === input);
        pickingInput = index < 0 ? null : input;
        const active = pickingInput !== null;
        element.dataset.picking = active ? String(index) : "";
        element.classList.toggle("map-picking", active);
        rows.forEach((row, i) => row.pickButton.setAttribute("aria-pressed", String(i === index)));
        pickingHint.hidden = !active;
    }

    /**
     * 方位の欄の値の変化（直接の入力、増減、追加、削除）の通知。行の番号が変わっていれば指定中の番号を合わせ、
     * 指定中の行が削除されていればモードを抜けて、矢印を描き直す（spot-registry 要件 3.3、3.10）。
     */
    function onBearingsChange() {
        setPicking(pickingInput);
        redrawArrows();
    }

    /** 緯度・経度の欄を直接変えたときも、値が正しければマーカーを動かし、なければ消す。 */
    function syncPositionFromInputs() {
        const position = readPosition(latitudeInput, longitudeInput);
        if (position === null) {
            removeMarker();
            if (pickingInput !== null) {
                setPicking(null);
            }
        } else {
            showMarkerAt(position);
            pickGuidance.hidden = true;
        }
        redrawArrows();
        return position;
    }

    map.on("click", (event) => {
        if (pickingInput !== null) {
            // 方位指定のモードでは位置を動かさず、位置からクリックした地点への方位を対象の行の欄にだけ入れる（spot-registry 要件 3.4）
            const input = pickingInput;
            setPicking(null);
            if (marker !== null) {
                input.value = String(initialBearingDeg(marker.getLatLng(), event.latlng.wrap()));
                // 直接の入力と同じ通知の経路で矢印を描き直す
                input.dispatchEvent(new Event("input", { bubbles: true }));
            }
            return;
        }
        writePosition(event.latlng);
        redrawArrows();
    });

    // 行ごとの地図での指定のボタン。行の追加で増えるボタンも受けられるよう、まとまりで受ける
    bearingGroup.addEventListener("click", (event) => {
        const button = event.target.closest("[data-bearing-pick]");
        if (button === null || !bearingGroup.contains(button)) {
            return;
        }
        const row = bearings.rows().find((candidate) => candidate.pickButton === button);
        if (row === undefined) {
            return;
        }
        if (pickingInput === row.input) {
            // 同じ行のボタンをもう一度押すと取り消す
            setPicking(null);
            return;
        }
        if (marker === null) {
            // 位置が未指定なら案内を出し、方位は変えない（spot-registry 要件 3.5）
            pickGuidance.hidden = false;
            return;
        }
        // モードに入る。別の行で指定中なら、対象をこの行に移す
        pickGuidance.hidden = true;
        setPicking(row.input);
    });

    for (const input of [latitudeInput, longitudeInput]) {
        input.addEventListener("input", syncPositionFromInputs);
        input.addEventListener("change", () => {
            if (syncPositionFromInputs() !== null) {
                map.panTo(marker.getLatLng());
            }
        });
    }

    // 入力欄の値から初期の状態を作る（新規、編集、検証エラーの再表示。spot-registry 要件 2.9、5.1）
    const initial = readPosition(latitudeInput, longitudeInput);
    if (initial === null && element.dataset.locateCurrent === "true") {
        // 位置が未指定の新規の画面は地図の初期範囲で開く（spot-registry 要件 9.1）
        applyInitialMapExtent(map, element);
    } else if (initial === null) {
        // 編集の画面では現在地を求めない（spot-registry 要件 9.8）
        showJapan(map);
    } else {
        map.setView(initial, SPOT_ZOOM);
    }
    // 方位の欄の部品は操作のボタンを表示するので、地図ができてから初期化する（初期化では通知しない）
    bearings = initBearingInputs(bearingGroup, { onChange: onBearingsChange });
    setPicking(null);
    syncPositionFromInputs();
    return map;
}
