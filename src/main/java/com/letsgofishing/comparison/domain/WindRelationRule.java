package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;

/// 風向と海側の方位の関係の判定。風向（風が吹いてくる方位）と海側の方位（岸から海へ向かう方位）から、
/// 向かい風・追い風・横風を決める（spot-comparison 要件 3.2、5.3）。
///
/// - 2 つの方位の円周上の差（0〜180 度、小さいほう）を d とする
/// - d が向かい風の角度以下なら [WindRelation#HEADWIND]（海側から陸へ吹く）
/// - 180 − d が追い風の角度以下なら [WindRelation#TAILWIND]（陸側から海へ吹く）
/// - それ以外は [WindRelation#CROSSWIND]
///
/// 境目ちょうどは内側に含む。角度は「向かい風・追い風・横風を判定する角度」の設定で、合計が 180 度以下なので重ならない
/// （spot-comparison design「WindRelationRule」）。
public final class WindRelationRule {

    private static final double FULL_CIRCLE_DEG = 360.0;
    private static final double HALF_CIRCLE_DEG = 180.0;

    private final int headWindWithinDeg;
    private final int tailWindWithinDeg;

    /// @param windDirection 向かい風・追い風・横風を判定する角度を持つ、風向の採点の設定
    public WindRelationRule(WindDirectionScoring windDirection) {
        this.headWindWithinDeg = windDirection.headWindWithinDeg();
        this.tailWindWithinDeg = windDirection.tailWindWithinDeg();
    }

    /// 風向と海側の方位の関係を返す。
    ///
    /// @param windDirectionDeg 風向（度）。風が吹いてくる方位で、北を 0 とした時計回り
    /// @param seawardBearingDeg 釣り場の海側の方位（度）。北を 0 とした時計回り
    public WindRelation judge(double windDirectionDeg, int seawardBearingDeg) {
        double difference = circularDifference(windDirectionDeg, seawardBearingDeg);
        if (difference <= headWindWithinDeg) {
            return WindRelation.HEADWIND;
        }
        if (HALF_CIRCLE_DEG - difference <= tailWindWithinDeg) {
            return WindRelation.TAILWIND;
        }
        return WindRelation.CROSSWIND;
    }

    /// 2 つの方位の円周上の差のうち小さいほう（0〜180 度）。0 度と 360 度をまたぐ差も正しく求める。
    private static double circularDifference(double a, double b) {
        double raw = ((a - b) % FULL_CIRCLE_DEG + FULL_CIRCLE_DEG) % FULL_CIRCLE_DEG;
        return Math.min(raw, FULL_CIRCLE_DEG - raw);
    }
}
