package com.letsgofishing.conditions.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// テスト用の [TideTableFetcher]。
///
/// - [#willReturn] で地点・年ごとに決めた結果を、何度呼ばれても返す
/// - 決めていない地点・年で呼ばれたら [IllegalStateException]
/// - 呼ばれた地点・年を [#calls()] に記録する（年ごとに 1 回だけ取得することを確かめるため）
final class FakeTideTableFetcher implements TideTableFetcher {

    /// 1 回の呼び出しの引数。
    record Call(String stationCode, int year) {}

    private final Map<Call, TideTableFetch> results = new HashMap<>();
    private final List<Call> calls = new ArrayList<>();

    /// 地点・年の結果を決める。
    FakeTideTableFetcher willReturn(String stationCode, int year, TideTableFetch result) {
        results.put(new Call(stationCode, year), result);
        return this;
    }

    /// これまでの呼び出し（古い順）。
    List<Call> calls() {
        return List.copyOf(calls);
    }

    @Override
    public TideTableFetch fetch(String stationCode, int year) {
        Call call = new Call(stationCode, year);
        calls.add(call);
        TideTableFetch result = results.get(call);
        if (result == null) {
            throw new IllegalStateException("no scripted result for " + stationCode + " " + year);
        }
        return result;
    }
}
