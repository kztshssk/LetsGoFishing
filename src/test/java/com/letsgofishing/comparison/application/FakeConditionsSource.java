package com.letsgofishing.comparison.application;

import com.letsgofishing.core.Coordinates;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;

/// テスト用の [ConditionsSource]。複数のスレッドから同時に呼ばれてよい。
///
/// - [#willReturn] で座標ごとに決めた結果を、何度呼ばれても返す
/// - 決めていない座標で呼ばれたら [IllegalStateException]
/// - 呼ばれた引数を [#calls()] に、回数を [#callCount()] に記録する（1 釣り場につき 1 回だけ要求することを確かめるため、
///   spot-comparison 要件 11.3）
/// - 同時に呼ばれている数を [#concurrentCalls()] に、その最大を [#maxConcurrentCalls()] に記録する（同時に要求する
///   釣り場数の上限を守ることを確かめるため、spot-comparison 要件 11.2）。呼び出しが重なるように、[#delayEachCall] で
///   1 回ごとに待たせられる
final class FakeConditionsSource implements ConditionsSource {

    /// 1 回の呼び出しの引数。
    record Call(Coordinates location, @Nullable String tideStationCode, LocalDate startDate, LocalDate endDate) {}

    private final Map<Coordinates, ConditionsLookup> results = new ConcurrentHashMap<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final AtomicInteger concurrent = new AtomicInteger();
    private final AtomicInteger maxConcurrent = new AtomicInteger();
    private volatile Duration delay = Duration.ZERO;

    /// 座標の結果を決める。
    FakeConditionsSource willReturn(Coordinates location, ConditionsLookup result) {
        results.put(location, result);
        return this;
    }

    /// 呼び出しのたびに、結果を返す前に待つ時間を決める。
    FakeConditionsSource delayEachCall(Duration delay) {
        this.delay = delay;
        return this;
    }

    /// これまでの呼び出し（呼ばれた順）。
    List<Call> calls() {
        return List.copyOf(calls);
    }

    /// これまでに呼ばれた回数。
    int callCount() {
        return calls.size();
    }

    /// いま同時に呼ばれている数。
    int concurrentCalls() {
        return concurrent.get();
    }

    /// これまでに同時に呼ばれていた数の最大。呼ばれていなければ 0。
    int maxConcurrentCalls() {
        return maxConcurrent.get();
    }

    @Override
    public ConditionsLookup find(
            Coordinates location, @Nullable String tideStationCode, LocalDate startDate, LocalDate endDate) {
        calls.add(new Call(location, tideStationCode, startDate, endDate));
        int now = concurrent.incrementAndGet();
        maxConcurrent.accumulateAndGet(now, Math::max);
        try {
            if (!delay.isZero()) {
                Thread.sleep(delay);
            }
            ConditionsLookup result = results.get(location);
            if (result == null) {
                throw new IllegalStateException("no scripted result for " + location);
            }
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        } finally {
            concurrent.decrementAndGet();
        }
    }
}
