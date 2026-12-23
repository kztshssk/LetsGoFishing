package com.letsgofishing.comparison.adapter.out.spots;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.domain.ComparedSpot;
import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.FindSpotsUseCase;
import com.letsgofishing.spots.SpotId;
import com.letsgofishing.spots.SpotView;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/// spots の比較対象を、順と全項目を保ったまま写すことを確かめる（spot-comparison 要件 1.1、design「SpotSourceAdapter・ConditionsSourceAdapter」）。
class SpotSourceAdapterTest {

    private static final Coordinates MERA = new Coordinates(34.92, 139.83);
    private static final Coordinates TATEYAMA = new Coordinates(34.99, 139.86);

    @Test
    void 比較対象の釣り場を上流の順のまま全項目写す() {
        var adapter = new SpotSourceAdapter(new FixedFindSpots(List.of(
                view("布良漁港", MERA, com.letsgofishing.spots.SpotType.BREAKWATER, 180, "メモ", "MR"),
                view("館山夕日桟橋", TATEYAMA, com.letsgofishing.spots.SpotType.SURF, 270, null, null))));

        assertThat(adapter.findComparisonTargets())
                .containsExactly(
                        new ComparedSpot("布良漁港", MERA, SpotType.BREAKWATER, 180, "MR"),
                        new ComparedSpot("館山夕日桟橋", TATEYAMA, SpotType.SURF, 270, null));
    }

    @Test
    void 比較対象が0件なら空を返す() {
        var adapter = new SpotSourceAdapter(new FixedFindSpots(List.of()));

        assertThat(adapter.findComparisonTargets()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(com.letsgofishing.spots.SpotType.class)
    void 上流の種別は同じ名前の種別に写る(com.letsgofishing.spots.SpotType upstream) {
        var adapter = new SpotSourceAdapter(new FixedFindSpots(List.of(view("布良漁港", MERA, upstream, 0, null, null))));

        assertThat(adapter.findComparisonTargets())
                .singleElement()
                .extracting(ComparedSpot::type)
                .isEqualTo(SpotType.valueOf(upstream.name()));
    }

    private static SpotView view(
            String name,
            Coordinates location,
            com.letsgofishing.spots.SpotType type,
            int seawardBearingDeg,
            String memo,
            String tideStationCode) {
        return new SpotView(SpotId.generate(), name, location, type, seawardBearingDeg, memo, true, tideStationCode);
    }

    /// 比較対象として、与えた一覧をそのまま返す読み取りの入力 port。
    private record FixedFindSpots(List<SpotView> targets) implements FindSpotsUseCase {

        @Override
        public List<SpotView> findAll() {
            return targets;
        }

        @Override
        public List<SpotView> findComparisonTargets() {
            return targets;
        }

        @Override
        public Optional<SpotView> findById(SpotId id) {
            return targets.stream().filter(spot -> spot.id().equals(id)).findFirst();
        }
    }
}
