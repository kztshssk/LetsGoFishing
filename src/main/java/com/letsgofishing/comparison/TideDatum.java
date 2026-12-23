package com.letsgofishing.comparison;

/// 潮位の基準面の写し。conditions の基準面と同じ概念・同じ値で、上流から写すのは `adapter/out/conditions` だけ。
public enum TideDatum {
    /// 潮位表の基準面（気象庁の潮位表）。
    TIDE_TABLE_DATUM,
    /// 平均海面（代替の潮位）。
    MEAN_SEA_LEVEL
}
