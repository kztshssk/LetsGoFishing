package com.letsgofishing.comparison.application;

import com.letsgofishing.comparison.domain.ComparedSpot;
import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/// 比較対象の釣り場の出力 port。実装は spots の公開 API を呼んで写す（architecture.md「他モジュールの呼び出し方」）。
@SecondaryPort
public interface SpotSource {

    /// 比較対象の釣り場を名前順で返す（spot-comparison 要件 1.1）。
    ///
    /// @return 比較対象が 0 件なら空
    List<ComparedSpot> findComparisonTargets();
}
