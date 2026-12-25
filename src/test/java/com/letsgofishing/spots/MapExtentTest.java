package com.letsgofishing.spots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

/// 地図の範囲の不変条件（spot-registry design「FindInitialMapExtentUseCase / FindInitialMapExtentService」）を確かめる。
class MapExtentTest {

    @Test
    void 南が北以下で西が東以下なら作れる() {
        MapExtent extent = new MapExtent(35.0, 139.0, 36.0, 140.0);

        assertThat(extent.south()).isEqualTo(35.0);
        assertThat(extent.west()).isEqualTo(139.0);
        assertThat(extent.north()).isEqualTo(36.0);
        assertThat(extent.east()).isEqualTo(140.0);
    }

    @Test
    void 南と北や西と東が同じ値の範囲も作れる() {
        MapExtent extent = new MapExtent(35.0, 139.0, 35.0, 139.0);

        assertThat(extent.south()).isEqualTo(extent.north());
        assertThat(extent.west()).isEqualTo(extent.east());
    }

    @Test
    void 地球上の範囲の両端を受け付ける() {
        MapExtent extent = new MapExtent(-90, -180, 90, 180);

        assertThat(extent.north()).isEqualTo(90);
        assertThat(extent.east()).isEqualTo(180);
    }

    @Test
    void 南が北より大きい範囲を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(36.0, 139.0, 35.0, 140.0));
    }

    @Test
    void 西が東より大きい範囲を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(35.0, 140.0, 36.0, 139.0));
    }

    @Test
    void 緯度と経度の範囲外の値を拒否する() {
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(-90.1, 139.0, 36.0, 140.0));
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(35.0, 139.0, 90.1, 140.0));
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(35.0, -180.1, 36.0, 140.0));
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(35.0, 139.0, 36.0, 180.1));
        assertThatIllegalArgumentException().isThrownBy(() -> new MapExtent(Double.NaN, 139.0, 36.0, 140.0));
    }
}
