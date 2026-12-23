package com.letsgofishing.comparison.application;

import com.letsgofishing.comparison.domain.ComparedSpot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/// テスト用の、メモリ上の [SpotSource]。
///
/// - [#findComparisonTargets()] は入れた順で返す。port は名前順を約束するので、テストは名前順に入れる
/// - 呼ばれた回数を [#calls()] に記録する（一覧を 1 回表示するごとに 1 回だけ読むことを確かめるため）
final class InMemorySpotSource implements SpotSource {

    private final List<ComparedSpot> spots = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    /// 比較対象の釣り場を入れる（テストの前提を作るため）。
    InMemorySpotSource with(ComparedSpot... initial) {
        spots.addAll(Arrays.asList(initial));
        return this;
    }

    /// これまでに呼ばれた回数。
    int calls() {
        return calls.get();
    }

    @Override
    public List<ComparedSpot> findComparisonTargets() {
        calls.incrementAndGet();
        return List.copyOf(spots);
    }
}
