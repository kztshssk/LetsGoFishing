package com.letsgofishing.spots.adapter.in.web;

import com.letsgofishing.core.Coordinates;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/// 地図の初期範囲を求める要求の現在地（緯度・経度、度）と入力の検証（spot-registry 要件 9.3、9.9。design「InitialMapExtentController と
/// CurrentLocationForm」）。
///
/// 検証するのは地球上の範囲（緯度 -90〜90、経度 -180〜180）だけで、釣り場の登録の「日本周辺の範囲」では検証しない。日本の外の現在地は区域が決まらない
/// ことで扱う（spot-registry 要件 9.6）。値は判定に使うだけで、保存もログへの出力もしない（spot-registry 要件 9.9）。
// 入力の検証の前は項目が空でありうるので @Nullable を付ける。Bean Validation の @NotNull は「空なら検証エラー」の意味で、型の null の注釈ではない
@SuppressWarnings("MultipleNullnessAnnotations")
public class CurrentLocationForm {

    @NotNull
    @DecimalMin("-90")
    @DecimalMax("90")
    private @Nullable Double latitude;

    @NotNull
    @DecimalMin("-180")
    @DecimalMax("180")
    private @Nullable Double longitude;

    /// 検証を通った値を現在地の座標にする。
    ///
    /// @throws NullPointerException 緯度か経度が未入力（検証を通っていない）
    Coordinates toCoordinates() {
        return new Coordinates(
                Objects.requireNonNull(latitude, "latitude"), Objects.requireNonNull(longitude, "longitude"));
    }

    public @Nullable Double getLatitude() {
        return latitude;
    }

    public void setLatitude(@Nullable Double latitude) {
        this.latitude = latitude;
    }

    public @Nullable Double getLongitude() {
        return longitude;
    }

    public void setLongitude(@Nullable Double longitude) {
        this.longitude = longitude;
    }
}
