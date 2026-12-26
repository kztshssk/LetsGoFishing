package com.letsgofishing.spots.adapter.in.web;

/// 画面から送れない形の方位の欄の名前（添字が数でない、または 256 以上）を受けたことを表す（design.md「エラー処理」）。
///
/// {@link SpotFormController} がデータバインドの前に投げ、{@link SpotWebExceptionHandler} が入力の誤りとして 400 にする。
/// Spring の {@code InvalidPropertyException} をそのまま扱わないのは、方位の欄でない原因（プログラムの誤り）まで 400 で隠さないため。
class MalformedBearingFieldException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String fieldName;

    MalformedBearingFieldException(String fieldName) {
        super("Malformed seaward bearing field: " + fieldName);
        this.fieldName = fieldName;
    }

    /// 受けた欄の名前。
    String fieldName() {
        return fieldName;
    }
}
