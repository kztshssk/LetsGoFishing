package com.letsgofishing.comparison;

/// 潮位の動き。セルの時刻の潮位が上げか下げか、満潮・干潮の付近かを表す（spot-comparison 要件 3.1）。
public enum TideMovement {
    /// 上げ。次の満干が満潮。
    RISING,
    /// 下げ。次の満干が干潮。
    FALLING,
    /// 満潮付近。満潮の前後の時間の内。
    NEAR_HIGH,
    /// 干潮付近。干潮の前後の時間の内。
    NEAR_LOW
}
