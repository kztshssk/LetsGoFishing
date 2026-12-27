package com.letsgofishing.spots.domain;

import com.letsgofishing.spots.SpotConstraints;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/// 海側の方位の並び。1 つの釣り場が持つ 1〜4 つの方位で、同じ値を含まず、値の小さい順に並ぶ
/// （spot-registry 要件 2.11〜2.14、3.6、3.16、design「Spot と値オブジェクト」）。
///
/// 生成時に値の小さい順に並べ、変更できないリストで持つ。渡したリストを後で変えても並びは変わらない。
/// 重複は等しい値だけで判定し、値の近さ（85° と 95° など）は問わない（spot-registry 要件 2.14）。
///
/// @param values 方位。値の小さい順に並べ直して持つ
public record SeawardBearings(List<SeawardBearing> values) {

    /// @throws IllegalArgumentException 方位が 1〜4 つでない、または同じ値の方位を含む
    public SeawardBearings {
        int count = values.size();
        if (count < SpotConstraints.BEARINGS_MIN_COUNT || count > SpotConstraints.BEARINGS_MAX_COUNT) {
            throw new IllegalArgumentException("seaward bearings count must be between "
                    + SpotConstraints.BEARINGS_MIN_COUNT + " and " + SpotConstraints.BEARINGS_MAX_COUNT + ": "
                    + count);
        }
        Set<SeawardBearing> seen = new HashSet<>();
        for (SeawardBearing bearing : values) {
            if (!seen.add(bearing)) {
                throw new IllegalArgumentException("seaward bearings must not contain duplicates: " + values);
            }
        }
        values = values.stream()
                .sorted(Comparator.comparingInt(SeawardBearing::valueDeg))
                .toList();
    }

    /// 整数度のリストから作る。
    ///
    /// @param degrees 方位（整数度）。順は問わない
    /// @throws IllegalArgumentException 方位が 1〜4 つでない、同じ値を含む、または 0〜359 の範囲の外の値を含む
    public static SeawardBearings ofDegrees(List<Integer> degrees) {
        return new SeawardBearings(degrees.stream().map(SeawardBearing::new).toList());
    }

    /// 方位の整数度を値の小さい順に返す。変更できない。
    public List<Integer> degrees() {
        return values.stream().map(SeawardBearing::valueDeg).toList();
    }

    /// 最も小さい方位。古い列（`seaward_bearing_deg`）に書く値で、移行の間だけ使う。
    public SeawardBearing smallest() {
        return values.getFirst();
    }
}
