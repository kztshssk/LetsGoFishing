package com.letsgofishing.comparison;

/// 釣り場の種別の写し。spots の種別と同じ概念・同じ値で、上流から写すのは `adapter/out/spots` だけ。表示名は Web アダプタが持つ。
public enum SpotType {
    /// 堤防。
    BREAKWATER,
    /// 磯。
    ROCKY,
    /// サーフ。
    SURF
}
