package com.letsgofishing.comparison;

/// 欠けているデータの種類。行の警告で、取得状態が欠損のデータや古いデータを示す（spot-comparison 要件 8.3、8.4）。
public enum DataKind {
    /// 気象（風・降水・天気）。
    WEATHER,
    /// 波。
    WAVES,
    /// 潮汐。
    TIDE
}
