package com.letsgofishing.spots;

import com.letsgofishing.core.Coordinates;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 登録・編集の入力。入力アダプタで検証を通った値で、ドメインの生成で不変条件を再確認する。
 *
 * @param seawardBearingsDeg 海側の方位の並び。入力の順のまま持ち、並べ替えと検査はドメインで行う
 * @param memo メモ。なければ null
 * @param tideStationCode 潮位観測地点コードの上書き。なければ null（上書きの解除）
 */
public record SpotDraft(
        String name,
        Coordinates location,
        SpotType type,
        List<Integer> seawardBearingsDeg,
        @Nullable String memo,
        boolean comparisonTarget,
        @Nullable String tideStationCode) {

    public SpotDraft {
        seawardBearingsDeg = List.copyOf(seawardBearingsDeg);
    }

    /**
     * 移行用。方位が 1 つの古い形の構築子。comparison のテストが前提のデータの登録に使っている。spot-comparison の改訂の後に消す。
     *
     * @param seawardBearingDeg 海側の方位（0〜359）
     * @param memo メモ。なければ null
     * @param tideStationCode 潮位観測地点コードの上書き。なければ null
     */
    public SpotDraft(
            String name,
            Coordinates location,
            SpotType type,
            int seawardBearingDeg,
            @Nullable String memo,
            boolean comparisonTarget,
            @Nullable String tideStationCode) {
        this(name, location, type, List.of(seawardBearingDeg), memo, comparisonTarget, tideStationCode);
    }
}
