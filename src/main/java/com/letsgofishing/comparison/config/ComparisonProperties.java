package com.letsgofishing.comparison.config;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.domain.DisplaySettings;
import com.letsgofishing.comparison.domain.ScoringParameters;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale;
import com.letsgofishing.comparison.domain.TimeSlotSelector;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/// 比較画面の採点と表示の設定（`letsgofishing.comparison.*`）。誤りがあれば起動を失敗させ、不正な項目名を示す
/// （spot-comparison 要件 9.4、error-handling.md「設定の誤りは起動時に止める」）。
///
/// 既定値は jar の中の `application.yml` に置き、運用者の設定ファイル（`./config/comparison.yml`）があればその値が優先される
/// （spot-comparison 要件 9.3、9.5）。既定値をここ（`@DefaultValue`）に持たないので、どの項目も欠ければ起動しない。
/// 種別・潮回りごとの値は、値ごとの構成要素を持つ `record` にし、欠けた値がその項目名でエラーになるようにする
/// （spot-comparison design「ComparisonProperties」）。
///
/// @param display 表示の設定（spot-comparison 要件 9.2）
/// @param scoring 採点パラメータ（spot-comparison 要件 9.1）
@Validated
@ConfigurationProperties("letsgofishing.comparison")
public record ComparisonProperties(
        @Valid @NotNull Display display, @Valid @NotNull Scoring scoring) {

    // 設定の検証の上限（spot-comparison 要件 9.4）。根拠の要件は各項目の @param に書く
    private static final int MAX_SPOTS_UPPER_BOUND = 50;
    private static final int MAX_CONCURRENT_REQUESTS_UPPER_BOUND = 10;
    private static final int BASE_SCORE_UPPER_BOUND = 100;
    // 向かい風・追い風の角度の上限。風と海側の方位のなす角は 0〜180°
    private static final int WIND_RELATION_ANGLE_UPPER_BOUND_DEG = 180;
    private static final int TIME_WINDOW_UPPER_BOUND_HOURS = 6;

    /// ユースケースに渡す、素の Java の採点パラメータに変える。設定の検証を通った後に呼ぶ。
    public ScoringParameters toScoringParameters() {
        return scoring.toScoringParameters();
    }

    /// ユースケースに渡す、素の Java の表示の設定に変える。設定の検証を通った後に呼ぶ。
    public DisplaySettings toDisplaySettings() {
        return display.toDisplaySettings();
    }

    /// 表示の設定（`display.*`）。
    ///
    /// @param maxSpots 表示上限。1 以上 50 以下（spot-comparison 要件 1.4）
    /// @param daytimeStart 表示範囲「日中」の開始の時刻（`HH:mm`、spot-comparison 要件 2.6）
    /// @param daytimeEnd 表示範囲「日中」の終了の時刻。開始より後で、どの表示間隔でも日中に列が 1 つ以上ある（spot-comparison 要件 9.6）
    /// @param maxConcurrentRequests 同時に要求する釣り場数の上限。1 以上 10 以下（spot-comparison 要件 11.2）
    public record Display(
            @NotNull @Min(1) @Max(MAX_SPOTS_UPPER_BOUND) Integer maxSpots,
            @NotNull LocalTime daytimeStart,
            @NotNull LocalTime daytimeEnd,

            @NotNull @Min(1) @Max(MAX_CONCURRENT_REQUESTS_UPPER_BOUND)
            Integer maxConcurrentRequests) {

        /// 日中の開始は終了より前（同じ時刻では範囲にならない）。どちらかが未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "daytime-start must be before daytime-end")
        public boolean isDaytimeStartBeforeEnd() {
            return daytimeStart == null || daytimeEnd == null || daytimeStart.isBefore(daytimeEnd);
        }

        /// どの表示間隔でも、日中に列になる時刻が 1 つ以上ある（列が 0 個の一覧を出さない。spot-comparison 要件 9.6）。
        /// 表示間隔の全値を確かめるので、表示間隔を足しても検証が漏れない。
        /// どちらかが未設定か、開始が終了より前でなければ、その項目の検証と [#isDaytimeStartBeforeEnd()] に任せる
        /// （1 つの誤りに 2 つのエラーを出さない）。
        @AssertTrue(message = "daytime-start and daytime-end must include a time slot for every interval")
        public boolean isDaytimeSlotForEveryInterval() {
            if (daytimeStart == null || daytimeEnd == null || !daytimeStart.isBefore(daytimeEnd)) {
                return true;
            }
            return Arrays.stream(TimeInterval.values())
                    .allMatch(interval -> TimeSlotSelector.hasDaytimeSlot(interval, daytimeStart, daytimeEnd));
        }

        DisplaySettings toDisplaySettings() {
            return new DisplaySettings(maxSpots, daytimeStart, daytimeEnd, maxConcurrentRequests);
        }
    }

    /// 採点パラメータの設定（`scoring.*`、spot-comparison 要件 5.1〜5.10）。
    ///
    /// @param baseScore 基準点。0 以上 100 以下
    /// @param windSpeed 風速（m/s）のしきい値。点数は値とともに増えない
    /// @param windDirection 風向の採点
    /// @param waveHeight 有義波高（m）の、釣り場の種別ごとのしきい値
    /// @param precipitation 降水量（mm）のしきい値。点数は値とともに増えない
    /// @param movingTide 潮が動く時間帯（満潮・干潮の前後の時間と加点）
    /// @param tidePhasePoints 潮回りごとの点数
    /// @param mazume 朝まずめ・夕まずめ（日の出・日の入りの前後の時間と加点）
    public record Scoring(
            @NotNull @Min(0) @Max(BASE_SCORE_UPPER_BOUND) Integer baseScore,
            @Valid @NotNull NonIncreasingScale windSpeed,
            @Valid @NotNull WindDirection windDirection,
            @Valid @NotNull WaveHeight waveHeight,
            @Valid @NotNull NonIncreasingScale precipitation,
            @Valid @NotNull TimeWindowPoints movingTide,
            @Valid @NotNull TidePhasePoints tidePhasePoints,
            @Valid @NotNull TimeWindowPoints mazume) {

        ScoringParameters toScoringParameters() {
            Map<SpotType, ThresholdScale> waveHeightM = new EnumMap<>(SpotType.class);
            waveHeightM.put(SpotType.BREAKWATER, waveHeight.breakwater().toThresholdScale());
            waveHeightM.put(SpotType.ROCKY, waveHeight.rocky().toThresholdScale());
            waveHeightM.put(SpotType.SURF, waveHeight.surf().toThresholdScale());
            return new ScoringParameters(
                    baseScore,
                    windSpeed.toThresholdScale(),
                    windDirection.toWindDirectionScoring(),
                    waveHeightM,
                    precipitation.toThresholdScale(),
                    movingTide.window(),
                    movingTide.points(),
                    tidePhasePoints.toMap(),
                    mazume.window(),
                    mazume.points());
        }
    }

    /// しきい値の 1 段（`thresholds[n]`）。値が `below` 未満なら `points` にする。
    ///
    /// @param below しきい値。正の有限の値
    /// @param points この段の加点・減点
    public record Threshold(
            @NotNull @Positive Double below, @NotNull Integer points) {

        /// `below` は有限（無限大・非数では段を区切れない。[ThresholdScale.Threshold] の約束）。未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "below must be finite")
        public boolean isBelowFinite() {
            return isFiniteOrNull(below);
        }
    }

    /// しきい値の段（有義波高）。`below` は段の順に厳密に増える。点数の増減は問わない（サーフは波が少しある方が高い）。
    ///
    /// @param thresholds 段。`below` の昇順。1 段以上
    /// @param pointsAtOrAbove どの段にも当たらない（値が最後の `below` 以上の）ときの点数
    public record Scale(
            @NotEmpty List<@Valid @NotNull Threshold> thresholds,
            @NotNull Integer pointsAtOrAbove) {

        /// `below` が段の順に厳密に増える。値の欠けた段は、その項目の検証に任せる。
        @AssertTrue(message = "thresholds[].below must be in strictly ascending order")
        public boolean isThresholdsAscending() {
            return isAscending(thresholds);
        }

        ThresholdScale toThresholdScale() {
            return ComparisonProperties.toThresholdScale(thresholds, pointsAtOrAbove);
        }
    }

    /// しきい値の段（風速・降水量）。`below` は段の順に厳密に増え、点数は値とともに増えない（強い風・多い雨ほど低い）。
    ///
    /// @param thresholds 段。`below` の昇順。1 段以上
    /// @param pointsAtOrAbove どの段にも当たらない（値が最後の `below` 以上の）ときの点数。最後の段の点数以下
    public record NonIncreasingScale(
            @NotEmpty List<@Valid @NotNull Threshold> thresholds,
            @NotNull Integer pointsAtOrAbove) {

        /// `below` が段の順に厳密に増える。値の欠けた段は、その項目の検証に任せる。
        @AssertTrue(message = "thresholds[].below must be in strictly ascending order")
        public boolean isThresholdsAscending() {
            return isAscending(thresholds);
        }

        /// 段の順（`points-at-or-above` を最後とする）に点数が増えない。値の欠けた段は、その項目の検証に任せる。
        @AssertTrue(message = "thresholds[].points and points-at-or-above must not increase")
        public boolean isPointsNonIncreasing() {
            if (thresholds == null || thresholds.stream().anyMatch(t -> t == null || t.points() == null)) {
                return true;
            }
            Integer previous = null;
            for (Threshold threshold : thresholds) {
                if (previous != null && threshold.points() > previous) {
                    return false;
                }
                previous = threshold.points();
            }
            return previous == null || pointsAtOrAbove == null || pointsAtOrAbove <= previous;
        }

        ThresholdScale toThresholdScale() {
            return ComparisonProperties.toThresholdScale(thresholds, pointsAtOrAbove);
        }
    }

    /// 風向の採点（`scoring.wind-direction.*`、spot-comparison 要件 5.3〜5.5）。
    ///
    /// @param headWindWithinDeg 向かい風とみなす、風向と海側の方位の差の上限（度）。0 以上 180 以下
    /// @param tailWindWithinDeg 追い風とみなす、風向と海側の反対の方位の差の上限（度）。0 以上 180 以下
    /// @param headWindPoints 向かい風の点数（重みを掛ける前）。0 以下
    /// @param tailWindPoints 追い風の点数（重みを掛ける前）。0 以上
    /// @param minWindSpeedMs 風向の採点を行う風速（m/s）の下限。0 以上の有限の値
    /// @param spotTypeWeights 種別ごとの重み
    public record WindDirection(
            @NotNull @Min(0) @Max(WIND_RELATION_ANGLE_UPPER_BOUND_DEG)
            Integer headWindWithinDeg,

            @NotNull @Min(0) @Max(WIND_RELATION_ANGLE_UPPER_BOUND_DEG)
            Integer tailWindWithinDeg,

            @NotNull @Max(0) Integer headWindPoints,
            @NotNull @Min(0) Integer tailWindPoints,
            @NotNull @PositiveOrZero Double minWindSpeedMs,
            @Valid @NotNull SpotTypeWeights spotTypeWeights) {

        /// 風速の下限は有限（無限大・非数では風向の採点が決まらない）。未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "min-wind-speed-ms must be finite")
        public boolean isMinWindSpeedMsFinite() {
            return isFiniteOrNull(minWindSpeedMs);
        }

        /// 向かい風・追い風・横風を判定する角度の合計は 180 度以下（超えると、向かい風と追い風の範囲が重なる）。
        /// どちらかが未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "head-wind-within-deg + tail-wind-within-deg must be 180 or less")
        public boolean isWindRelationAnglesTotalAtMost180() {
            return headWindWithinDeg == null
                    || tailWindWithinDeg == null
                    || headWindWithinDeg + tailWindWithinDeg <= WIND_RELATION_ANGLE_UPPER_BOUND_DEG;
        }

        WindDirectionScoring toWindDirectionScoring() {
            Map<SpotType, Double> weights = new EnumMap<>(SpotType.class);
            weights.put(SpotType.BREAKWATER, spotTypeWeights.breakwater());
            weights.put(SpotType.ROCKY, spotTypeWeights.rocky());
            weights.put(SpotType.SURF, spotTypeWeights.surf());
            return new WindDirectionScoring(
                    headWindWithinDeg, tailWindWithinDeg, headWindPoints, tailWindPoints, minWindSpeedMs, weights);
        }
    }

    /// 種別ごとの重み（`spot-type-weights.*`、spot-comparison 要件 5.4）。どれも 0 以上の有限の値。
    public record SpotTypeWeights(
            @NotNull @PositiveOrZero Double breakwater,
            @NotNull @PositiveOrZero Double rocky,
            @NotNull @PositiveOrZero Double surf) {

        /// 重みは有限（無限大・非数を掛けると点数が決まらない）。未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "breakwater must be finite")
        public boolean isBreakwaterFinite() {
            return isFiniteOrNull(breakwater);
        }

        /// 重みは有限。未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "rocky must be finite")
        public boolean isRockyFinite() {
            return isFiniteOrNull(rocky);
        }

        /// 重みは有限。未設定なら、その項目の検証に任せる。
        @AssertTrue(message = "surf must be finite")
        public boolean isSurfFinite() {
            return isFiniteOrNull(surf);
        }
    }

    /// 有義波高の、種別ごとのしきい値（`wave-height.*`、spot-comparison 要件 5.6）。
    public record WaveHeight(
            @Valid @NotNull Scale breakwater,
            @Valid @NotNull Scale rocky,
            @Valid @NotNull Scale surf) {}

    /// 潮回りごとの点数（`tide-phase-points.*`、spot-comparison 要件 5.9）。
    public record TidePhasePoints(
            @NotNull Integer ooshio,
            @NotNull Integer nakashio,
            @NotNull Integer koshio,
            @NotNull Integer nagashio,
            @NotNull Integer wakashio) {

        Map<TidePhase, Integer> toMap() {
            Map<TidePhase, Integer> points = new EnumMap<>(TidePhase.class);
            points.put(TidePhase.OOSHIO, ooshio);
            points.put(TidePhase.NAKASHIO, nakashio);
            points.put(TidePhase.KOSHIO, koshio);
            points.put(TidePhase.NAGASHIO, nagashio);
            points.put(TidePhase.WAKASHIO, wakashio);
            return points;
        }
    }

    /// 前後の時間と加点（潮が動く時間帯、朝まずめ・夕まずめ。spot-comparison 要件 5.8、5.10）。
    ///
    /// @param window 満潮・干潮、日の出・日の入りの時刻より前と後の長さ。0 より長く 6 時間以下
    /// @param points 時間内の時刻の加点。0 以上
    public record TimeWindowPoints(
            @NotNull @DurationMin(inclusive = false) @DurationMax(hours = TIME_WINDOW_UPPER_BOUND_HOURS)
            Duration window,

            @NotNull @PositiveOrZero Integer points) {}

    private static boolean isFiniteOrNull(Double value) {
        return value == null || Double.isFinite(value);
    }

    private static boolean isAscending(List<Threshold> thresholds) {
        if (thresholds == null || thresholds.stream().anyMatch(t -> t == null || t.below() == null)) {
            return true;
        }
        for (int i = 1; i < thresholds.size(); i++) {
            if (!(thresholds.get(i - 1).below() < thresholds.get(i).below())) {
                return false;
            }
        }
        return true;
    }

    private static ThresholdScale toThresholdScale(List<Threshold> thresholds, int pointsAtOrAbove) {
        return new ThresholdScale(
                thresholds.stream()
                        .map(Objects::requireNonNull)
                        .map(t -> new ThresholdScale.Threshold(t.below(), t.points()))
                        .toList(),
                pointsAtOrAbove);
    }
}
