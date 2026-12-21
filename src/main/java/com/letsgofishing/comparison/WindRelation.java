package com.letsgofishing.comparison;

/// 風向と釣り場の海側の方位の関係。風向は風が吹いてくる方位、海側の方位は岸から海へ向かう方位で比べる（spot-comparison 要件 3.2）。
public enum WindRelation {
    /// 向かい風。海から岸へ吹く風（風向が海側の方位に近い）。
    HEADWIND,
    /// 追い風。岸から海へ吹く風（風向が海側の方位の反対に近い）。
    TAILWIND,
    /// 横風。向かい風にも追い風にも当たらない風。
    CROSSWIND
}
