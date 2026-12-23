package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TidePhase;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/// 採点パラメータ。参考スコアの算出に使う設定を、Spring に依存しない素の Java で持つ（spot-comparison 要件 9.1）。
///
/// 設定（`ComparisonProperties`）の検証を通った値から作る。コンストラクタは、種別ごと・潮回りごとの値がすべての種別・潮回りを
/// 持つことを確かめ、違えば [IllegalArgumentException] にする。しきい値の昇順は [ThresholdScale] が確かめる
/// （spot-comparison design「ThresholdScale・ScoringParameters」）。マップは変更できない形で持つ。
///
/// @param baseScore 基準点（spot-comparison 要件 5.1）
/// @param windSpeedMs 風速（m/s）のしきい値（spot-comparison 要件 5.2）
/// @param windDirection 風向の採点（spot-comparison 要件 5.3〜5.5）
/// @param waveHeightM 有義波高（m）の、釣り場の種別ごとのしきい値。すべての種別を持つ（spot-comparison 要件 5.6）
/// @param precipitationMm 降水量（mm）のしきい値（spot-comparison 要件 5.7）
/// @param tideEventWindow 満潮・干潮の前後の時間。潮が動く時間帯とみなす、満潮・干潮の時刻より前と後の長さ（spot-comparison 要件 5.8）
/// @param movingTidePoints 潮が動く時間帯の加点
/// @param tidePhasePoints 潮回りごとの点数。すべての潮回りを持つ（spot-comparison 要件 5.9）
/// @param sunEventWindow 日の出・日の入りの前後の時間。朝まずめ・夕まずめとみなす、日の出・日の入りの時刻より前と後の長さ
///     （spot-comparison 要件 5.10）
/// @param mazumePoints 朝まずめ・夕まずめの加点
public record ScoringParameters(
        int baseScore,
        ThresholdScale windSpeedMs,
        WindDirectionScoring windDirection,
        Map<SpotType, ThresholdScale> waveHeightM,
        ThresholdScale precipitationMm,
        Duration tideEventWindow,
        int movingTidePoints,
        Map<TidePhase, Integer> tidePhasePoints,
        Duration sunEventWindow,
        int mazumePoints) {

    public ScoringParameters {
        Objects.requireNonNull(windSpeedMs, "windSpeedMs must not be null");
        Objects.requireNonNull(windDirection, "windDirection must not be null");
        Objects.requireNonNull(precipitationMm, "precipitationMm must not be null");
        Objects.requireNonNull(tideEventWindow, "tideEventWindow must not be null");
        Objects.requireNonNull(sunEventWindow, "sunEventWindow must not be null");
        waveHeightM = Map.copyOf(waveHeightM);
        tidePhasePoints = Map.copyOf(tidePhasePoints);
        requireAllKeys("waveHeightM", waveHeightM.keySet(), EnumSet.allOf(SpotType.class));
        requireAllKeys("tidePhasePoints", tidePhasePoints.keySet(), EnumSet.allOf(TidePhase.class));
    }

    /// 風向の採点。風向と海側の方位の関係（向かい風・追い風・横風）で加点・減点する（spot-comparison 要件 5.3〜5.5）。
    ///
    /// 約束: `spotTypeWeights` はすべての種別を持つ。違えば [IllegalArgumentException]。マップは変更できない形で持つ。
    ///
    /// @param headWindWithinDeg 向かい風とみなす、風向と海側の方位の差の上限（度）
    /// @param tailWindWithinDeg 追い風とみなす、風向と海側の反対の方位の差の上限（度）
    /// @param headWindPoints 向かい風の点数。種別ごとの重みを掛ける前の値で、0 以下
    /// @param tailWindPoints 追い風の点数。種別ごとの重みを掛ける前の値で、0 以上
    /// @param minWindSpeedMs 風向の採点を行う風速（m/s）の下限。これ未満なら加点・減点しない（spot-comparison 要件 5.5）
    /// @param spotTypeWeights 種別ごとの重み（spot-comparison 要件 5.4）
    public record WindDirectionScoring(
            int headWindWithinDeg,
            int tailWindWithinDeg,
            int headWindPoints,
            int tailWindPoints,
            double minWindSpeedMs,
            Map<SpotType, Double> spotTypeWeights) {

        public WindDirectionScoring {
            spotTypeWeights = Map.copyOf(spotTypeWeights);
            requireAllKeys("spotTypeWeights", spotTypeWeights.keySet(), EnumSet.allOf(SpotType.class));
        }
    }

    private static <E extends Enum<E>> void requireAllKeys(String name, Set<E> actual, Set<E> expected) {
        Set<E> missing = EnumSet.copyOf(expected);
        missing.removeAll(actual);
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(name + " に値のないキーがあります: " + missing);
        }
    }
}
