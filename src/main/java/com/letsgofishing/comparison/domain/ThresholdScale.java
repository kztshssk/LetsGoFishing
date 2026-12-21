package com.letsgofishing.comparison.domain;

import java.util.List;

/// しきい値の段。採点項目の値を区切って点数を決める（spot-comparison 要件 5.2、5.6、5.7）。
///
/// 段は `below` の昇順に並び、値が `below` 未満になった最初の段の点数にする。ちょうど `below` の値は次の段に入る。
/// どの段にも当たらなければ（値が最後の `below` 以上なら）`pointsAtOrAbove` にする。
///
/// 約束: `below` は有限で、段の順に厳密に増える（同じ値が続けば後の段に届かないため）。違えば [IllegalArgumentException]。
/// 設定から作るときは設定の検証を通った後なので起こらない（spot-comparison design「ThresholdScale・ScoringParameters」）。
///
/// @param thresholds 段。`below` の昇順。変更できない形で持つ
/// @param pointsAtOrAbove どの段にも当たらないときの点数
public record ThresholdScale(List<Threshold> thresholds, int pointsAtOrAbove) {

    public ThresholdScale {
        thresholds = List.copyOf(thresholds);
        for (int i = 1; i < thresholds.size(); i++) {
            if (!(thresholds.get(i - 1).below() < thresholds.get(i).below())) {
                throw new IllegalArgumentException("しきい値が昇順ではありません: " + thresholds);
            }
        }
    }

    /// しきい値の 1 段。値が `below` 未満なら `points` にする。
    ///
    /// @param below しきい値。有限の値
    /// @param points この段の加点・減点
    public record Threshold(double below, int points) {

        public Threshold {
            if (!Double.isFinite(below)) {
                throw new IllegalArgumentException("しきい値が有限ではありません: " + below);
            }
        }
    }

    /// 値に当たる段の点数。
    ///
    /// @param value 採点項目の値。欠けた値はこのメソッドに渡さず、呼び出し側でデータなしにする
    /// @return 値が `below` 未満になった最初の段の点数。どの段にも当たらなければ `pointsAtOrAbove`
    public int pointsFor(double value) {
        for (Threshold threshold : thresholds) {
            if (value < threshold.below()) {
                return threshold.points();
            }
        }
        return pointsAtOrAbove;
    }
}
