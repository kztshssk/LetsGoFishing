package com.letsgofishing.comparison.domain;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/// 時刻の列から、ある時刻の前後の時間内で最も近い時刻を探す。潮が動く時間帯（満干の前後）とまずめ（日の出・日の入りの前後）の
/// 判定に共通で使う（spot-comparison 要件 4.2、5.8、5.10）。
public final class NearestTime {

    private NearestTime() {}

    /// 前後の時間内にある時刻のうち、`t` に最も近いものを返す。
    ///
    /// @param times 候補の時刻。順は問わない
    /// @param window 前後の時間。差がちょうど前後の時間なら内側に含む
    /// @return 前後の時間内に時刻がなければ空。同じ近さが複数あれば早いほう
    public static Optional<ZonedDateTime> within(ZonedDateTime t, List<ZonedDateTime> times, Duration window) {
        return times.stream()
                .filter(time -> distance(t, time).compareTo(window) <= 0)
                .min(Comparator.comparing((ZonedDateTime time) -> distance(t, time))
                        .thenComparing(Comparator.naturalOrder()));
    }

    private static Duration distance(ZonedDateTime a, ZonedDateTime b) {
        return Duration.between(a, b).abs();
    }
}
