package com.letsgofishing.comparison;

/// 採点項目。参考スコアの加点・減点を決める条件ごとの項目。宣言の順が、根拠の並びと、最大の加点・減点が同点のときに選ぶ順になる。
public enum ScoringItem {
    /// 風速。弱いほど高い。
    WIND_SPEED,
    /// 風向と海側の方位の関係。向かい風は減点、追い風は加点し、釣り場の種別ごとの重みを掛ける。
    WIND_DIRECTION,
    /// 有義波高。釣り場の種別ごとのしきい値で点数を決める。
    WAVE_HEIGHT,
    /// 降水量。多いほど低い。
    PRECIPITATION,
    /// 潮が動く時間帯。満潮・干潮の前後の時間内なら加点する。
    MOVING_TIDE,
    /// 潮回り。その日の潮回りごとの点数。
    TIDE_PHASE,
    /// 朝まずめ・夕まずめ。日の出・日の入りの前後の時間内なら加点する（両方に当たっても 1 回）。
    MAZUME
}
