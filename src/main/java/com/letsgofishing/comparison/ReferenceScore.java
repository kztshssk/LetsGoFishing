package com.letsgofishing.comparison;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/// 参考スコア。1 つの釣り場・1 つの時刻の条件を 0〜100 の整数にまとめた参考値で、算出したか算出不可のどちらか
/// （spot-comparison 要件 5.1、7.3）。最終的な判断は利用者が下す。
public sealed interface ReferenceScore {

    /// 算出した参考スコアと根拠。
    ///
    /// 約束: `unclampedTotal` は `baseScore` と各項目の点数の合計、`clamped` は `unclampedTotal` が 0〜100 の外のときだけ true、
    /// `bases` は採点項目ごとに 1 つずつ [ScoringItem] の順に並ぶ（spot-comparison design「ドメインモデル」）。根拠は変更できない形で持つ。
    ///
    /// @param score 参考スコア。0〜100 に収めた値（spot-comparison 要件 5.1）
    /// @param baseScore 基準点
    /// @param unclampedTotal 範囲に収める前の合計（spot-comparison 要件 6.4）
    /// @param clamped 合計を 0〜100 に収めたなら true
    /// @param partial 1 つ以上の採点項目がデータなしなら true。欠けの印を付ける（spot-comparison 要件 7.2）
    /// @param bases 根拠。採点項目の順
    record Scored(
            int score, int baseScore, int unclampedTotal, boolean clamped, boolean partial, List<ScoreBasis> bases)
            implements ReferenceScore {

        /// 点数が同じ根拠どうしは、採点項目の順で先のものを前にする。
        private static final Comparator<ScoreBasis> ITEM_ORDER = Comparator.comparing(ScoreBasis::item);

        public Scored {
            bases = List.copyOf(bases);
        }

        /// 算出した参考スコアを作る。`clamped` は `score` と `unclampedTotal` が違うかで決める。
        ///
        /// @param score 参考スコア。0〜100 に収めた値
        /// @param baseScore 基準点
        /// @param unclampedTotal 範囲に収める前の合計
        /// @param partial 1 つ以上の採点項目がデータなしなら true
        /// @param bases 根拠。採点項目の順
        public static Scored of(int score, int baseScore, int unclampedTotal, boolean partial, List<ScoreBasis> bases) {
            return new Scored(score, baseScore, unclampedTotal, score != unclampedTotal, partial, bases);
        }

        /// 加点が最も大きい根拠。セルに項目名を出す（spot-comparison 要件 6.2）。
        ///
        /// @return 点数が正で最大の根拠。同点なら採点項目の順で先のもの。点数が正の項目がなければ空
        public Optional<ScoreBasis> topPlus() {
            return bases.stream()
                    .filter(basis -> basis.points() > 0)
                    .min(Comparator.comparingInt(ScoreBasis::points).reversed().thenComparing(ITEM_ORDER));
        }

        /// 減点が最も大きい根拠。セルに項目名を出す（spot-comparison 要件 6.2）。
        ///
        /// @return 点数が負で最小の根拠。同点なら採点項目の順で先のもの。点数が負の項目がなければ空
        public Optional<ScoreBasis> topMinus() {
            return bases.stream()
                    .filter(basis -> basis.points() < 0)
                    .min(Comparator.comparingInt(ScoreBasis::points).thenComparing(ITEM_ORDER));
        }
    }

    /// 算出不可。風速・有義波高・降水量のすべてが欠けている時刻で、スコアの代わりに「算出不可」を出す（spot-comparison 要件 7.3）。
    record NotScorable() implements ReferenceScore {}
}
