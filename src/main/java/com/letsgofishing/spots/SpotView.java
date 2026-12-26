package com.letsgofishing.spots;

import com.letsgofishing.core.Coordinates;
import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.modulith.NamedInterface;

/**
 * 釣り場の読み取り結果。不変の値で、受け取った側が変えても保存済みの釣り場には影響しない。
 *
 * <p>正規の構築子は方位のリストを写すだけで、件数・範囲・順・重複は検査しない（作るのは spots の {@code Spot#toView} だけで、そこで守られている）。
 *
 * @param id 識別子
 * @param name 名前（前後の空白を除いたもの）
 * @param location 緯度・経度（度）
 * @param type 種別
 * @param seawardBearingsDeg 海側の方位の並び。1〜4 つ、各 0〜359、値の小さい順、重複なし。岸から海へ向かう方向で、北 0°・時計回り。変更できない
 * @param memo メモ。未入力なら null
 * @param comparisonTarget 比較対象かどうか
 * @param tideStationCode 潮位観測地点コードの上書き（英大文字 2 文字）。上書きがなければ null
 */
@NamedInterface("query")
public record SpotView(
        SpotId id,
        String name,
        Coordinates location,
        SpotType type,
        List<Integer> seawardBearingsDeg,
        @Nullable String memo,
        boolean comparisonTarget,
        @Nullable String tideStationCode) {

    public SpotView {
        seawardBearingsDeg = List.copyOf(seawardBearingsDeg);
    }

    /**
     * 移行用。方位が 1 つの古い形の構築子。spot-comparison の改訂の後に消す。
     *
     * <p>comparison が使っているので {@code @Deprecated} は付けない（{@code -Werror} で comparison のビルドが落ちるため）。
     *
     * @param seawardBearingDeg 海側の方位（0〜359）
     * @param memo メモ。未入力なら null
     * @param tideStationCode 潮位観測地点コードの上書き。上書きがなければ null
     */
    public SpotView(
            SpotId id,
            String name,
            Coordinates location,
            SpotType type,
            int seawardBearingDeg,
            @Nullable String memo,
            boolean comparisonTarget,
            @Nullable String tideStationCode) {
        this(id, name, location, type, List.of(seawardBearingDeg), memo, comparisonTarget, tideStationCode);
    }

    /**
     * 移行用。最も小さい方位を返す。spot-comparison が {@link #seawardBearingsDeg()} に移ったら消す。
     *
     * <p>comparison が使っているので {@code @Deprecated} は付けない。
     */
    public int seawardBearingDeg() {
        return Collections.min(seawardBearingsDeg);
    }
}
