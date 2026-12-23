package com.letsgofishing.comparison;

/// 潮回りの写し。conditions の潮回りと同じ概念・同じ値で、上流から写すのは `adapter/out/conditions` だけ。表示名は Web アダプタが持つ。
public enum TidePhase {
    /// 大潮。
    OOSHIO,
    /// 中潮。
    NAKASHIO,
    /// 小潮。
    KOSHIO,
    /// 長潮。
    NAGASHIO,
    /// 若潮。
    WAKASHIO
}
