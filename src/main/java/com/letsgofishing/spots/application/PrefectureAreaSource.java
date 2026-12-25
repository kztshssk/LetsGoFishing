package com.letsgofishing.spots.application;

import com.letsgofishing.spots.domain.PrefectureArea;
import java.util.List;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/// 都道府県の区域の出力 port。地図の初期範囲を決めるための、すべての都道府県の区域を返す（spot-registry 要件 9.3）。
@SecondaryPort
public interface PrefectureAreaSource {

    /// すべての都道府県の区域を返す。並び順は約束しない。
    ///
    /// @throws IllegalStateException 区域のデータを読めない、または形が違う
    List<PrefectureArea> loadAll();
}
