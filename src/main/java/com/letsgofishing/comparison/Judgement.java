package com.letsgofishing.comparison;

import java.time.ZonedDateTime;
import org.jspecify.annotations.Nullable;

/// 判定に使った値。採点項目ごとの種類を持ち、画面はここから判定の説明（例: 「向かい風 6.2 m/s（磯）」）を作る
/// （spot-comparison 要件 6.3）。ドメインは画面の言葉を持たない（error-handling.md）。
public sealed interface Judgement {

    /// データなし。判定に必要な値が欠けていたので加点・減点なしにした（spot-comparison 要件 7.1）。
    record NoData() implements Judgement {}

    /// 風速の判定。
    ///
    /// @param windSpeedMs 風速（m/s）
    record WindSpeed(double windSpeedMs) implements Judgement {}

    /// 風向の判定。
    ///
    /// @param relation 風向と海側の方位の関係
    /// @param windSpeedMs 風速（m/s）
    /// @param spotType 重みを選んだ釣り場の種別
    /// @param belowMinWindSpeed 風速が風向の採点を行う風速の下限未満で、0 点にしたなら true（spot-comparison 要件 5.5）
    record WindDirection(WindRelation relation, double windSpeedMs, SpotType spotType, boolean belowMinWindSpeed)
            implements Judgement {}

    /// 有義波高の判定。
    ///
    /// @param waveHeightM 有義波高（m）
    /// @param spotType しきい値を選んだ釣り場の種別
    /// @param farForecastPoint 波の予報地点が遠方警告の対象なら true。根拠に予報地点が遠いことを併記する（spot-comparison 要件 8.2）
    record WaveHeight(double waveHeightM, SpotType spotType, boolean farForecastPoint) implements Judgement {}

    /// 降水量の判定。
    ///
    /// @param precipitationMm 降水量（mm）
    record Precipitation(double precipitationMm) implements Judgement {}

    /// 潮が動く時間帯の判定。
    ///
    /// @param nearest 満潮・干潮の前後の時間内で最も近い満干。前後の時間の外なら null
    /// @param nearestIsHigh `nearest` が満潮なら true
    /// @param estimated 満干を代替の潮位の極値から推定したなら true
    record MovingTide(@Nullable TideEvent nearest, boolean nearestIsHigh, boolean estimated) implements Judgement {}

    /// 潮回りの判定。
    ///
    /// @param tidePhase その日の潮回り
    record TidePhaseOfDay(TidePhase tidePhase) implements Judgement {}

    /// 朝まずめ・夕まずめの判定。
    ///
    /// @param sunrise 日の出（Asia/Tokyo）。値がなければ null
    /// @param sunset 日の入り（Asia/Tokyo）。値がなければ null
    /// @param morning 朝まずめに当たるなら true
    /// @param evening 夕まずめに当たるなら true
    record Mazume(@Nullable ZonedDateTime sunrise, @Nullable ZonedDateTime sunset, boolean morning, boolean evening)
            implements Judgement {}
}
