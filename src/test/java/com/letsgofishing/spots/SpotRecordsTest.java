package com.letsgofishing.spots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.core.Coordinates;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpotRecordsTest {

    private static final Coordinates LOCATION = new Coordinates(35.13, 139.62);

    @Test
    void 読み取り結果はメモと観測地点コードがなければnullで表す() {
        SpotId id = SpotId.generate();

        SpotView view = new SpotView(id, "城ヶ島", LOCATION, SpotType.ROCKY, List.of(90, 270), null, true, null);

        assertThat(view.id()).isEqualTo(id);
        assertThat(view.name()).isEqualTo("城ヶ島");
        assertThat(view.location()).isEqualTo(LOCATION);
        assertThat(view.type()).isEqualTo(SpotType.ROCKY);
        assertThat(view.seawardBearingsDeg()).containsExactly(90, 270);
        assertThat(view.memo()).isNull();
        assertThat(view.comparisonTarget()).isTrue();
        assertThat(view.tideStationCode()).isNull();
    }

    @Test
    void 登録と編集の入力はメモと観測地点コードを省略できる() {
        SpotDraft draft = new SpotDraft("城ヶ島", LOCATION, SpotType.SURF, List.of(0), null, false, null);

        assertThat(draft.memo()).isNull();
        assertThat(draft.tideStationCode()).isNull();
        assertThat(draft.comparisonTarget()).isFalse();
    }

    @Test
    void 読み取り結果の方位は渡したリストの写しで変更できない() {
        List<Integer> bearings = new ArrayList<>(List.of(90, 270));

        SpotView view = new SpotView(SpotId.generate(), "城ヶ島", LOCATION, SpotType.ROCKY, bearings, null, true, null);
        bearings.add(0);

        assertThat(view.seawardBearingsDeg()).containsExactly(90, 270);
        assertThatThrownBy(() -> view.seawardBearingsDeg().add(0)).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void 移行用の構築子は方位が1つの並びを作る() {
        SpotView view = new SpotView(SpotId.generate(), "城ヶ島", LOCATION, SpotType.ROCKY, 180, null, true, null);

        assertThat(view.seawardBearingsDeg()).containsExactly(180);
        assertThat(view.seawardBearingDeg()).isEqualTo(180);
    }

    @Test
    void 移行用のアクセサは最も小さい方位を返す() {
        SpotView view =
                new SpotView(SpotId.generate(), "城ヶ島", LOCATION, SpotType.ROCKY, List.of(90, 270), null, true, null);

        assertThat(view.seawardBearingDeg()).isEqualTo(90);
    }

    @Test
    void 登録と編集の入力の方位は入力の順のまま持つ() {
        SpotDraft draft = new SpotDraft("城ヶ島", LOCATION, SpotType.SURF, List.of(270, 90), null, false, null);

        assertThat(draft.seawardBearingsDeg()).containsExactly(270, 90);
    }

    @Test
    void 登録と編集の入力の移行用の構築子は方位が1つの並びを作る() {
        SpotDraft draft = new SpotDraft("城ヶ島", LOCATION, SpotType.SURF, 180, null, false, null);

        assertThat(draft.seawardBearingsDeg()).containsExactly(180);
    }

    @Test
    void 入力の上限と範囲の定数はdesignの契約どおりである() {
        assertThat(SpotConstraints.NAME_MAX_LENGTH).isEqualTo(50);
        assertThat(SpotConstraints.MEMO_MAX_LENGTH).isEqualTo(1000);
        assertThat(SpotConstraints.LATITUDE_MIN).isEqualTo("20");
        assertThat(SpotConstraints.LATITUDE_MAX).isEqualTo("46");
        assertThat(SpotConstraints.LONGITUDE_MIN).isEqualTo("122");
        assertThat(SpotConstraints.LONGITUDE_MAX).isEqualTo("154");
        assertThat(SpotConstraints.BEARING_MIN_DEG).isZero();
        assertThat(SpotConstraints.BEARING_MAX_DEG).isEqualTo(359);
        assertThat(SpotConstraints.TIDE_STATION_CODE_PATTERN).isEqualTo("^[A-Za-z0-9]{2}$");
    }
}
