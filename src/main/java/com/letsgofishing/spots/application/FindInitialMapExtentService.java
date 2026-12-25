package com.letsgofishing.spots.application;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.FindInitialMapExtentUseCase;
import com.letsgofishing.spots.MapExtent;
import com.letsgofishing.spots.domain.PrefectureArea;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/// [FindInitialMapExtentUseCase] の実装。都道府県の区域を生成時に 1 回だけ読み、不変のリストで持つ（spot-registry design
/// 「FindInitialMapExtentUseCase / FindInitialMapExtentService」）。
///
/// - 区域は同梱の静的なデータなので、アプリのメモリに持ってよい（DB のデータをキャッシュしない方針の対象外）
/// - 都道府県コードの昇順、同じ都道府県では区域の名前の順（名前のない区域が先）に調べ、最初に現在地を含んだ区域の範囲を返す。
///   境界の線の上の点は、どちらかの区域に決まればよい
/// - 現在地は判定に使うだけで、保存もログへの出力もしない（spot-registry 要件 9.9）。DB に触れないのでトランザクションを使わない
///
/// Bean は `config` で生成する。
public class FindInitialMapExtentService implements FindInitialMapExtentUseCase {

    /// 調べる順。同じ都道府県では、分けていない区域（本土の側）を島々の区域より先にする。
    private static final Comparator<PrefectureArea> SEARCH_ORDER = Comparator.comparing(PrefectureArea::prefectureCode)
            .thenComparing(PrefectureArea::areaName, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final List<PrefectureArea> areas;

    /// 区域を読み、調べる順に並べて持つ。
    ///
    /// @throws IllegalStateException 区域が 0 件（データの欠落に起動時に気づくため、起動を失敗させる）
    public FindInitialMapExtentService(PrefectureAreaSource source) {
        Objects.requireNonNull(source, "source must not be null");
        List<PrefectureArea> sorted =
                source.loadAll().stream().sorted(SEARCH_ORDER).toList();
        if (sorted.isEmpty()) {
            throw new IllegalStateException("no prefecture areas were loaded");
        }
        this.areas = sorted;
    }

    @Override
    public Optional<MapExtent> findInitialMapExtent(Coordinates currentLocation) {
        Objects.requireNonNull(currentLocation, "currentLocation must not be null");
        return areas.stream()
                .filter(area -> area.contains(currentLocation))
                .findFirst()
                .map(PrefectureArea::extent);
    }
}
