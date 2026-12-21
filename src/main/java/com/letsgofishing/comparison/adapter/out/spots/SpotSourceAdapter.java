package com.letsgofishing.comparison.adapter.out.spots;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.application.SpotSource;
import com.letsgofishing.comparison.domain.ComparedSpot;
import com.letsgofishing.spots.FindSpotsUseCase;
import com.letsgofishing.spots.SpotView;
import java.util.List;
import org.springframework.stereotype.Component;

/// 出力 port [SpotSource] の、spots の [FindSpotsUseCase] による実装（spot-comparison 要件 1.1、
/// design「SpotSourceAdapter・ConditionsSourceAdapter」）。
///
/// - 順は spots が返す名前順のまま変えない
/// - 読み取りだけで、釣り場の登録・編集・削除・比較対象フラグの変更は呼ばない（spot-comparison 要件 1.6）
/// - 種別は `default` のない `switch` 式で写す。spots に種別が増えたら、実行時ではなくコンパイルで失敗させるため
@Component
public class SpotSourceAdapter implements SpotSource {

    private final FindSpotsUseCase findSpots;

    SpotSourceAdapter(FindSpotsUseCase findSpots) {
        this.findSpots = findSpots;
    }

    @Override
    public List<ComparedSpot> findComparisonTargets() {
        var targets = findSpots.findComparisonTargets();
        return targets.stream().map(SpotSourceAdapter::toComparedSpot).toList();
    }

    private static ComparedSpot toComparedSpot(SpotView view) {
        return new ComparedSpot(
                view.name(),
                view.location(),
                toSpotType(view.type()),
                view.seawardBearingDeg(),
                view.tideStationCode());
    }

    private static SpotType toSpotType(com.letsgofishing.spots.SpotType type) {
        return switch (type) {
            case BREAKWATER -> SpotType.BREAKWATER;
            case ROCKY -> SpotType.ROCKY;
            case SURF -> SpotType.SURF;
        };
    }
}
