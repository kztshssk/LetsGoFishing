package com.letsgofishing.comparison.application;

import com.letsgofishing.comparison.domain.ConditionsSnapshot;
import com.letsgofishing.core.Coordinates;
import java.time.LocalDate;
import java.util.Objects;
import org.jmolecules.architecture.hexagonal.SecondaryPort;
import org.jspecify.annotations.Nullable;

/// 1 釣り場の条件データの出力 port。実装は conditions の公開 API を呼んで写す（architecture.md「他モジュールの呼び出し方」）。
///
/// **取得できなければ例外にしない**: 1 釣り場の失敗で比較一覧全体を失敗させず、その行だけを「取得できなかった」にするため
/// （spot-comparison 要件 7.4、error-handling.md「一部だけの失敗」）。実装は、想定外の例外も含めて捕まえ、
/// [ConditionsLookup.Unavailable] を返す。
///
/// 呼ぶ側は、一覧を 1 回表示するごとに 1 釣り場につき 1 回だけ呼ぶ（spot-comparison 要件 11.3）。
/// 複数の釣り場を並行して呼んでよい（spot-comparison 要件 11.2）ので、実装はスレッド安全にする。
@SecondaryPort
public interface ConditionsSource {

    /// 1 釣り場の、期間の各日の条件データを返す。
    ///
    /// @param location 釣り場の緯度・経度（度）
    /// @param tideStationCode 潮位観測地点コードの上書き。上書きがなければ null
    /// @param startDate 期間の初日（含む）
    /// @param endDate 期間の最終日（含む）
    /// @return 見つかった条件データ、または取得できなかった。例外は投げない
    ConditionsLookup find(
            Coordinates location, @Nullable String tideStationCode, LocalDate startDate, LocalDate endDate);

    /// 1 釣り場の条件データの結果。sealed なので、`default` のない switch では両方の場合を扱わないとコンパイルできない。
    sealed interface ConditionsLookup {

        /// 条件データが見つかった。一部のソースが欠けていても、取得状態を写しに持ってここに入る。
        ///
        /// @param snapshot 条件データの写し
        record Found(ConditionsSnapshot snapshot) implements ConditionsLookup {

            public Found {
                Objects.requireNonNull(snapshot, "snapshot must not be null");
            }
        }

        /// 条件データを取得できなかった（spot-comparison 要件 7.4）。理由は実装がログに出し、ここには持たない。
        record Unavailable() implements ConditionsLookup {}
    }
}
