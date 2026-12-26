package com.letsgofishing.comparison.domain;

import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TideMovement;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/// 潮位の動きの判定。ある時刻の潮位が上げ・下げ・満潮付近・干潮付近のどれかを決める（spot-comparison 要件 3.1、4.2）。
///
/// 満干は条件データの全日分（日付の境目の前後の日を含む）を渡す。0 時台・23 時台も前後の日の満干で決めるため
/// （spot-comparison design「TideMovementRule」）。
public final class TideMovementRule {

    private TideMovementRule() {}

    /// 時刻の潮位の動きを返す。
    ///
    /// 1. 満潮・干潮の前後の時間内なら [TideMovement#NEAR_HIGH]・[TideMovement#NEAR_LOW]。両方に当たるときは近いほう、
    ///    同じ近さなら満潮付近
    /// 1. それ以外は、時刻より後の最初の満干が満潮なら [TideMovement#RISING]、干潮なら [TideMovement#FALLING]
    /// 1. 後に満干がなければ、時刻より前の最後の満干が干潮なら上げ、満潮なら下げ
    ///
    /// @param highs 満潮。順は問わない
    /// @param lows 干潮。順は問わない
    /// @param tideEventWindow 満潮・干潮の前後の時間。境目ちょうどは内側
    /// @return 満潮も干潮もなければ null
    public static @Nullable TideMovement movement(
            ZonedDateTime t, List<TideEvent> highs, List<TideEvent> lows, Duration tideEventWindow) {
        if (highs.isEmpty() && lows.isEmpty()) {
            return null;
        }
        Optional<ZonedDateTime> nearHigh = NearestTime.within(t, times(highs), tideEventWindow);
        Optional<ZonedDateTime> nearLow = NearestTime.within(t, times(lows), tideEventWindow);
        if (nearHigh.isPresent() || nearLow.isPresent()) {
            if (nearLow.isEmpty()) {
                return TideMovement.NEAR_HIGH;
            }
            if (nearHigh.isEmpty()) {
                return TideMovement.NEAR_LOW;
            }
            return distance(t, nearHigh.get()).compareTo(distance(t, nearLow.get())) <= 0
                    ? TideMovement.NEAR_HIGH
                    : TideMovement.NEAR_LOW;
        }
        Optional<ZonedDateTime> nextHigh =
                times(highs).stream().filter(t::isBefore).min(Comparator.naturalOrder());
        Optional<ZonedDateTime> nextLow =
                times(lows).stream().filter(t::isBefore).min(Comparator.naturalOrder());
        if (nextHigh.isPresent() || nextLow.isPresent()) {
            boolean highComesFirst =
                    nextLow.isEmpty() || (nextHigh.isPresent() && nextHigh.get().isBefore(nextLow.get()));
            return highComesFirst ? TideMovement.RISING : TideMovement.FALLING;
        }
        Optional<ZonedDateTime> lastHigh = times(highs).stream().max(Comparator.naturalOrder());
        Optional<ZonedDateTime> lastLow = times(lows).stream().max(Comparator.naturalOrder());
        boolean lowWasLast =
                lastHigh.isEmpty() || (lastLow.isPresent() && lastLow.get().isAfter(lastHigh.get()));
        return lowWasLast ? TideMovement.RISING : TideMovement.FALLING;
    }

    private static Duration distance(ZonedDateTime a, ZonedDateTime b) {
        return Duration.between(a, b).abs();
    }

    private static List<ZonedDateTime> times(List<TideEvent> events) {
        return events.stream().map(TideEvent::time).toList();
    }
}
