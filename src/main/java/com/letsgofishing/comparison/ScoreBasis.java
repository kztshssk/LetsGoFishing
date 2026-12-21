package com.letsgofishing.comparison;

/// 根拠の 1 項目。採点項目ごとの加点・減点と、判定に使った値（spot-comparison 要件 6.3）。
///
/// @param item 採点項目
/// @param points 加点・減点。正なら加点、負なら減点。判定に必要な値が欠けていれば 0（spot-comparison 要件 7.1）
/// @param judgement 判定に使った値。画面は判定の説明をここから作る
public record ScoreBasis(ScoringItem item, int points, Judgement judgement) {}
