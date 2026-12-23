package com.letsgofishing.comparison.application;

import com.letsgofishing.core.Coordinates;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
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
/// - 時間に頼らずに呼び出しを重ねるには、[#holdCalls()] で呼び出しを止めておき、[#awaitEntered] で入った数を待ってから
///   [#releaseCalls()] で放す。止めている間に割り込まれたら、割り込みの状態を戻して [IllegalStateException] にする
final class FakeConditionsSource implements ConditionsSource {

    /// 1 回の呼び出しの引数。
    record Call(Coordinates location, @Nullable String tideStationCode, LocalDate startDate, LocalDate endDate) {}

    private final Map<Coordinates, ConditionsLookup> results = new ConcurrentHashMap<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final AtomicInteger concurrent = new AtomicInteger();
    private final AtomicInteger maxConcurrent = new AtomicInteger();
    private final Semaphore entered = new Semaphore(0);
    private volatile Duration delay = Duration.ZERO;
    private volatile @Nullable CountDownLatch gate;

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

    /// これからの呼び出しを、[#releaseCalls()] まで結果を返さずに止める。
    FakeConditionsSource holdCalls() {
        this.gate = new CountDownLatch(1);
        return this;
    }

    /// 止めている呼び出しと、これからの呼び出しを放す。
    void releaseCalls() {
        CountDownLatch current = gate;
        if (current != null) {
            current.countDown();
        }
    }

    /// 入った呼び出しのうち、まだ数えていないものを `count` 回分待って数える。
    ///
    /// @return `timeout` までに `count` 回分入ったら true。false なら何も数えない
    boolean awaitEntered(int count, Duration timeout) throws InterruptedException {
        return entered.tryAcquire(count, timeout.toNanos(), TimeUnit.NANOSECONDS);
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
        entered.release();
        try {
            CountDownLatch current = gate;
            if (current != null) {
                current.await();
            }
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
