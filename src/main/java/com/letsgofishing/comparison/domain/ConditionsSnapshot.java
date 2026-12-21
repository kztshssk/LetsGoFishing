package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.Attribution;
import com.letsgofishing.comparison.HourlyValues;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TidePhase;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// 1 釣り場の条件データの写し。conditions の結果から比較に使う項目を写したもので、上流から写すのは `adapter/out/conditions` だけ
/// （spot-comparison design「ComparedSpot・ConditionsSnapshot（写し）」）。
///
/// 値がない項目は null のまま持ち、0 にしない（spot-comparison design「データモデル」）。リストは変更できない形で持つ。
///
/// @param hourly 時間別の値。要求した期間の各日の 0〜23 時
/// @param daily 日別の値。要求した期間の各日
/// @param weather 気象（風・降水・天気）の取得状態
/// @param waves 波の取得状態
/// @param tide 潮汐の取得状態
/// @param waveForecastPointDistanceKm 釣り場から波の予報地点までの距離（km）。波の予報地点がなければ null
/// @param farFromLocation 波の予報地点が釣り場から遠いなら true（spot-comparison 要件 8.1）
/// @param tideDatum 潮位の基準面。潮汐データがなければ null
/// @param tideFallbackReason 潮位を代替のソースにした理由。代替していない、または理由がなければ null（spot-comparison 要件 4.3）
/// @param attributions 出典
public record ConditionsSnapshot(
        List<HourlyValues> hourly,
        List<DailyValues> daily,
        SourceSnapshot weather,
        SourceSnapshot waves,
        SourceSnapshot tide,
        @Nullable Double waveForecastPointDistanceKm,
        boolean farFromLocation,
        @Nullable TideDatum tideDatum,
        @Nullable SourceProblem tideFallbackReason,
        List<Attribution> attributions) {

    public ConditionsSnapshot {
        hourly = List.copyOf(hourly);
        daily = List.copyOf(daily);
        attributions = List.copyOf(attributions);
    }

    /// 1 日分の日別の値の写し。リストは変更できない形で持つ。
    ///
    /// @param date 日付（Asia/Tokyo）
    /// @param highTides 満潮。時刻の昇順。潮汐データがなければ空
    /// @param lowTides 干潮。時刻の昇順。潮汐データがなければ空
    /// @param tideEventsEstimated 満潮・干潮を代替の潮位の極値から推定したなら true（spot-comparison 要件 4.3）
    /// @param sunrise 日の出（Asia/Tokyo）。値がなければ null
    /// @param sunset 日の入り（Asia/Tokyo）。値がなければ null
    /// @param tidePhase 潮回り
    public record DailyValues(
            LocalDate date,
            List<TideEvent> highTides,
            List<TideEvent> lowTides,
            boolean tideEventsEstimated,
            @Nullable ZonedDateTime sunrise,
            @Nullable ZonedDateTime sunset,
            TidePhase tidePhase) {

        public DailyValues {
            highTides = List.copyOf(highTides);
            lowTides = List.copyOf(lowTides);
        }
    }

    /// 1 つのソース（気象・波・潮汐）の取得状態の写し。
    ///
    /// @param state 取得状態
    /// @param fetchedAt 使ったデータの取得時刻。データがなければ null
    /// @param stale 予報を取り直せず、保存していた予報で代用したなら true（spot-comparison 要件 8.4）
    /// @param problem 欠損・代替・古いデータの理由。なければ null
    public record SourceSnapshot(
            SourceState state,
            @Nullable ZonedDateTime fetchedAt,
            boolean stale,
            @Nullable SourceProblem problem) {}

    /// ソースの取得状態の写し。conditions の取得状態と同じ概念・同じ値。
    public enum SourceState {
        /// 値を取得できた（許容期間内の古いデータを使った場合を含む）。
        OK,
        /// 値を取得できなかった。
        MISSING,
        /// 本来のソースの代わりに代替のソースを使った。
        FALLBACK
    }
}
