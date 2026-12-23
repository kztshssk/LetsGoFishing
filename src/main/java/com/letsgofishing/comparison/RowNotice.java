package com.letsgofishing.comparison;

import java.time.ZonedDateTime;
import org.jspecify.annotations.Nullable;

/// 行の警告。釣り場の行に出す、データの限界・欠け・鮮度・代替の知らせ（spot-comparison 要件 4.3、4.6、8.1、8.3、8.4）。
///
/// 行の中では、遠方の予報地点 → 欠けているデータ（気象・波の順）→ 潮汐データなし → 潮位の代替 → 古いデータ（気象・波・潮汐の順）に並べる。
public sealed interface RowNotice {

    /// 波の予報地点が遠方警告の対象。波の値が沖合の状況を表す（spot-comparison 要件 8.1）。
    ///
    /// @param distanceKm 釣り場から波の予報地点までの距離（km）
    record FarForecastPoint(double distanceKm) implements RowNotice {}

    /// 取得状態が欠損のデータがある（spot-comparison 要件 8.3）。潮汐の欠損は [NoTideData] で知らせる。
    ///
    /// @param kind 欠けているデータの種類（気象か波）
    record MissingData(DataKind kind) implements RowNotice {}

    /// 予報を取り直せず、保存していた予報で代用した古いデータを使った（spot-comparison 要件 8.4）。
    ///
    /// @param kind 古いデータの種類
    /// @param fetchedAt 古いデータを取得した時刻（Asia/Tokyo）
    record StaleData(DataKind kind, ZonedDateTime fetchedAt) implements RowNotice {}

    /// 潮位表を使えず、代替の潮位を使った（spot-comparison 要件 4.3）。
    ///
    /// @param reason 代替の理由。上流が理由を返さなければ null
    record TideFallback(@Nullable SourceProblem reason) implements RowNotice {}

    /// 潮汐データがない。潮位・満干はデータなしと出す（spot-comparison 要件 4.6）。
    record NoTideData() implements RowNotice {}
}
