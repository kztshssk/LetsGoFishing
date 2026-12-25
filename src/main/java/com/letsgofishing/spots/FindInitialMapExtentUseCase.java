package com.letsgofishing.spots;

import com.letsgofishing.core.Coordinates;
import java.util.Optional;
import org.jmolecules.architecture.hexagonal.PrimaryPort;

/// 地図の初期範囲を求める入力 port。現在地を含む都道府県の区域を探し、その全体が収まる範囲を返す（spot-registry 要件 9.3、9.6、9.9）。
///
/// spots の中の Web アダプタだけが使う。他のモジュールには渡さないので、名前付きインターフェース `query` に含めない。
@PrimaryPort
public interface FindInitialMapExtentUseCase {

    /// 現在地を含む都道府県の区域の全体が収まる範囲を返す。
    ///
    /// 境界の線の上の点のように複数の区域が含むときは、都道府県コードの小さい区域を選ぶ。現在地は判定に使うだけで、保存もログへの出力もしない（spot-registry 要件 9.9）。
    ///
    /// @return 現在地がどの区域にも属さない（海上、国外など）なら空（spot-registry 要件 9.6）
    Optional<MapExtent> findInitialMapExtent(Coordinates currentLocation);
}
