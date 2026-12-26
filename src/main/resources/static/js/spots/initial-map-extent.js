// 地図の初期範囲（spot-registry 要件 9.2〜9.7、9.9）。
// Leaflet 1.9.4（グローバルの L）を先に classic の <script> で読み込んでおき、このファイルは ES モジュールとして import する。
//
// 地図を日本全体で表示してから利用者の現在地を求め、サーバーに現在地の区域の範囲を問い合わせて、
// 決まればその範囲へ地図を移す。どの終わり方でもエラーの表示は出さず、日本全体の表示のままほかの操作を妨げない。
//
// E2E テストのために、状態を地図の要素の data-initial-map-extent に出す:
// locating → resolving → applied / outside、または unavailable / timed-out / cancelled。
// applied、outside、unavailable、timed-out、cancelled は終わりの状態で、そこから先は変わらない。
//
// 現在地は同じオリジンのサーバーへ要求の本文で送るだけで、URL にもブラウザの保存領域にも残さない（spot-registry 要件 9.9）。

import { showJapan } from "/js/core/base-map.js";

/** 地図を表示してから現在地を待つ時間の既定（ミリ秒。spot-registry 要件 9.5）。 */
const DEFAULT_TIMEOUT_MS = 10000;

/** 現在地から区域の範囲を返すサーバーのパス。 */
const INITIAL_MAP_EXTENT_PATH = "/spots/initial-map-extent";

/** getCurrentPosition の設定。10 分以内に得た位置は使い回してよい。 */
const GEOLOCATION_OPTIONS = Object.freeze({
    enableHighAccuracy: false,
    maximumAge: 600000,
    timeout: 10000,
});

/** 地図の操作とみなすイベント（クリック、ドラッグ、拡大・縮小のボタンとホイール、キーボード。spot-registry 要件 9.7）。 */
const INTERACTION_EVENTS = Object.freeze(["pointerdown", "wheel", "keydown"]);

/**
 * 操作の監視の設定。Leaflet のコントロール（拡大・縮小のボタンなど）はイベントの伝わりを止めることがあるので、
 * 地図の要素の中のどこで起きた操作も受けられるように捕捉の段階で受ける。
 * プログラムによる移動（fitBounds など）はこれらの DOM のイベントを出さないので、取り消しにならない。
 */
const INTERACTION_LISTENER_OPTIONS = Object.freeze({ capture: true, passive: true });

/** サーバーの範囲の JSON を Leaflet の [[南, 西], [北, 東]] にする。値が数でなければ null。 */
function toBounds(extent) {
    const values = [extent?.south, extent?.west, extent?.north, extent?.east];
    if (!values.every((value) => typeof value === "number" && Number.isFinite(value))) {
        return null;
    }
    const [south, west, north, east] = values;
    return [[south, west], [north, east]];
}

/**
 * 現在地をサーバーに送り、区域の範囲を問い合わせる。
 *
 * @param {GeolocationCoordinates} coords 現在地
 * @returns {Promise<{bounds: Array<Array<number>>|null, outside: boolean}>} 区域が決まれば bounds、
 *     どの区域にも属さなければ outside が true。通信やサーバーの失敗は reject する
 */
async function requestExtent(coords) {
    const response = await fetch(INITIAL_MAP_EXTENT_PATH, {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
        headers: { Accept: "application/json" },
        // URLSearchParams の本文は application/x-www-form-urlencoded で送られる
        body: new URLSearchParams({
            latitude: String(coords.latitude),
            longitude: String(coords.longitude),
        }),
    });
    if (response.status === 204) {
        return { bounds: null, outside: true };
    }
    if (response.status !== 200) {
        throw new Error(`unexpected status ${response.status}`);
    }
    const bounds = toBounds(await response.json());
    if (bounds === null) {
        throw new Error("invalid extent");
    }
    return { bounds, outside: false };
}

/**
 * 地図を日本全体で表示し、現在地の都道府県の区域が決まればその範囲へ移す（spot-registry 要件 9.2〜9.7）。
 *
 * 地図を表示した時点から options.timeoutMs の間に現在地が得られなければ打ち切り（timed-out）、
 * その前に地図の要素の上で操作があれば取り消す（cancelled）。どちらの後に届いた現在地も無視する。
 * 現在地を得た後（resolving）はタイマーと操作の監視を止め、サーバーの答えを当てる。
 *
 * @param {L.Map} map 対象の地図
 * @param {HTMLElement} element 地図の要素。状態を data-initial-map-extent に出す
 * @param {{timeoutMs?: number}} [options] 打ち切るまでの時間（既定 10000。テストのために変えられる）
 */
export function applyInitialMapExtent(map, element, options = {}) {
    const timeoutMs = options.timeoutMs ?? DEFAULT_TIMEOUT_MS;

    showJapan(map);
    element.dataset.initialMapExtent = "locating";

    if (!("geolocation" in navigator) || !window.isSecureContext) {
        element.dataset.initialMapExtent = "unavailable";
        return;
    }

    /** 現在地を待っている間だけ true。打ち切り・取り消し・取得・失敗のどれかで false になる。 */
    let waiting = true;
    let timer = null;

    const onInteraction = () => finishWaiting("cancelled");

    function stopWatching() {
        waiting = false;
        clearTimeout(timer);
        for (const type of INTERACTION_EVENTS) {
            element.removeEventListener(type, onInteraction, INTERACTION_LISTENER_OPTIONS);
        }
    }

    /** 現在地を待つのをやめ、状態を state にする。すでにやめていれば何もしない。 */
    function finishWaiting(state) {
        if (!waiting) {
            return;
        }
        stopWatching();
        element.dataset.initialMapExtent = state;
    }

    function onPosition(position) {
        if (!waiting) {
            // 打ち切りか取り消しの後に届いた現在地は使わない（spot-registry 要件 9.5、9.7）
            return;
        }
        stopWatching();
        element.dataset.initialMapExtent = "resolving";
        requestExtent(position.coords)
            .then(({ bounds, outside }) => {
                if (outside) {
                    element.dataset.initialMapExtent = "outside";
                    return;
                }
                map.fitBounds(bounds);
                element.dataset.initialMapExtent = "applied";
            })
            .catch(() => {
                // 通信やサーバーの失敗は表示せず、日本全体のままにする（spot-registry 要件 9.4）
                element.dataset.initialMapExtent = "unavailable";
            });
    }

    for (const type of INTERACTION_EVENTS) {
        element.addEventListener(type, onInteraction, INTERACTION_LISTENER_OPTIONS);
    }
    timer = setTimeout(() => finishWaiting("timed-out"), timeoutMs);

    try {
        navigator.geolocation.getCurrentPosition(
            onPosition,
            () => finishWaiting("unavailable"),
            GEOLOCATION_OPTIONS,
        );
    } catch {
        finishWaiting("unavailable");
    }
}
