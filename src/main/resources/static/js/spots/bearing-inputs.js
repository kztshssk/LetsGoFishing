// 方位の欄の管理（spot-registry 要件 2.9、3.7〜3.15）。DOM だけを扱い、Leaflet には依存しない。
// フォームの地図のスクリプト（spots/spot-form-map.js）が初期化し、欄の値の変化の通知で矢印を描き直す。
//
// 方位のまとまり（#seaward-bearings）の作り（spots/form.html）:
// - まとまりの要素の data-* に、追加した欄の値（data-default-bearing-deg）、欄の上限の数（data-max-count）と、
//   見出しと aria-label の文言（data-row-label、data-decrease-label、data-increase-label、data-pick-label、
//   data-remove-label。{0} は方位の番号、{1} は増減の角度）を持つ
// - 行（[data-bearing-rows] の中の [data-bearing-row]）は、見出しの label、増減のボタン（data-bearing-step に角度）、
//   方位の欄、地図での指定のボタン（data-bearing-pick）、削除のボタン（data-bearing-remove）を持つ
// - 追加のボタン（data-bearing-add）と、値・名前・番号を空けた行のひな形（template data-bearing-row-template）を持つ
//
// サーバーが描いた操作のボタンは、スクリプトが動くまで hidden になっている。初期化で表示する。
// 追加・削除のたびに、欄の名前と id を seawardBearingsDeg[0] / seawardBearingsDeg0 から連続した添字に振り直し、
// 見出しと aria-label の番号も振り直す（送る値の順は画面の並び順）。
// 追加のボタンは上限の数で、削除のボタンは欄が1つのときに無効にする（spot-registry 要件 3.9、3.11）。

import { stepBearingDeg } from "/js/spots/geo.js";

/** 文言の {0}、{1} … を順に値で置き換える。 */
function formatLabel(template, ...values) {
    return values.reduce((text, value, index) => text.replaceAll(`{${index}}`, String(value)), template);
}

/**
 * 方位のまとまりの欄を管理する。欄の値が変わったとき（直接の入力、増減、追加、削除）に onChange を引数なしで呼ぶ。
 * 初期化のときは呼ばない（呼び出し側が rows() で初期の状態を読む）。
 *
 * @param {HTMLElement} group 方位のまとまりの要素（#seaward-bearings）
 * @param {{onChange: () => void}} options 欄の値の変化を受ける関数
 * @returns {{rows: () => Array<{input: HTMLInputElement, pickButton: HTMLButtonElement}>}}
 *          rows() は、画面の並び順に各行の方位の欄と地図での指定のボタンを返す
 */
export function initBearingInputs(group, { onChange }) {
    const defaultDeg = Number(group.dataset.defaultBearingDeg);
    const maxCount = Number(group.dataset.maxCount);
    const labels = {
        row: group.dataset.rowLabel,
        decrease: group.dataset.decreaseLabel,
        increase: group.dataset.increaseLabel,
        pick: group.dataset.pickLabel,
        remove: group.dataset.removeLabel,
    };
    const rowsContainer = group.querySelector("[data-bearing-rows]");
    const addButton = group.querySelector("[data-bearing-add]");
    const template = group.querySelector("[data-bearing-row-template]");

    const rowElements = () => Array.from(rowsContainer.querySelectorAll("[data-bearing-row]"));
    const inputOf = (row) => row.querySelector("input");

    /** 行の欄の名前・id、見出し、行の中のボタンの aria-label を、添字 index（0 から）の番号にする。 */
    function numberRow(row, index) {
        const number = index + 1;
        const input = inputOf(row);
        input.name = `seawardBearingsDeg[${index}]`;
        input.id = `seawardBearingsDeg${index}`;
        const label = row.querySelector("label");
        label.htmlFor = input.id;
        label.textContent = formatLabel(labels.row, number);
        for (const button of row.querySelectorAll("[data-bearing-step]")) {
            const step = Number(button.dataset.bearingStep);
            const text = step < 0 ? labels.decrease : labels.increase;
            button.setAttribute("aria-label", formatLabel(text, number, Math.abs(step)));
        }
        row.querySelector("[data-bearing-pick]").setAttribute("aria-label", formatLabel(labels.pick, number));
        row.querySelector("[data-bearing-remove]").setAttribute("aria-label", formatLabel(labels.remove, number));
    }

    /** すべての行の番号を振り直し、件数で追加と削除のボタンの有効・無効を決める（spot-registry 要件 3.9、3.11）。 */
    function refresh() {
        const rows = rowElements();
        rows.forEach(numberRow);
        addButton.disabled = rows.length >= maxCount;
        for (const button of rowsContainer.querySelectorAll("[data-bearing-remove]")) {
            button.disabled = rows.length <= 1;
        }
    }

    /** 値を 180° にした欄の行をひな形から写して末尾に足し、その欄に移る（spot-registry 要件 3.8）。 */
    function addRow() {
        if (rowElements().length >= maxCount) {
            return;
        }
        const row = template.content.firstElementChild.cloneNode(true);
        inputOf(row).value = String(defaultDeg);
        rowsContainer.append(row);
        refresh();
        inputOf(row).focus();
        onChange();
    }

    /** 行を取り除き、同じ位置（末尾を消したときは新しい末尾）の欄に移る（spot-registry 要件 3.10）。 */
    function removeRow(row) {
        const rows = rowElements();
        if (rows.length <= 1) {
            return;
        }
        const index = rows.indexOf(row);
        row.remove();
        refresh();
        const remaining = rowElements();
        inputOf(remaining[Math.min(index, remaining.length - 1)]).focus();
        onChange();
    }

    /** 欄の値をボタンの角度だけ増減し、0〜359 で一周させる。使えない値なら既定値を起点にする（spot-registry 要件 3.13、3.14）。 */
    function stepRow(row, deltaDeg) {
        const input = inputOf(row);
        input.value = String(stepBearingDeg(input.value, deltaDeg, defaultDeg));
        onChange();
    }

    group.addEventListener("click", (event) => {
        const button = event.target.closest("button");
        if (button === null || !group.contains(button) || button.disabled) {
            return;
        }
        const row = button.closest("[data-bearing-row]");
        if (button.matches("[data-bearing-add]")) {
            addRow();
        } else if (row !== null && button.matches("[data-bearing-remove]")) {
            removeRow(row);
        } else if (row !== null && button.matches("[data-bearing-step]")) {
            stepRow(row, Number(button.dataset.bearingStep));
        }
    });

    group.addEventListener("input", (event) => {
        if (event.target.closest("[data-bearing-row]") !== null) {
            onChange();
        }
    });

    // スクリプトが動くまで隠していた操作のボタンを出す
    for (const button of group.querySelectorAll(
        "[data-bearing-rows] [data-bearing-step], [data-bearing-rows] [data-bearing-pick], [data-bearing-rows] [data-bearing-remove]",
    )) {
        button.hidden = false;
    }
    addButton.hidden = false;
    refresh();

    return {
        rows: () =>
            rowElements().map((row) => ({
                input: inputOf(row),
                pickButton: row.querySelector("[data-bearing-pick]"),
            })),
    };
}
