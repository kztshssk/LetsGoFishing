package com.letsgofishing.spots.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import com.letsgofishing.spots.domain.GeoPolygon;
import com.letsgofishing.spots.domain.PrefectureArea;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/// 地図の初期範囲のユースケースを、フェイクの区域の出力 port で確かめる（spot-registry 要件 9.3、9.6）。
class FindInitialMapExtentServiceTest {

    /// テスト用の区域の出力 port。入れた順で返し（並び順を約束しない port の性質を真似る）、読んだ回数を数える。
    private static final class FakePrefectureAreaSource implements PrefectureAreaSource {

        private final List<PrefectureArea> areas;
        private int loads;

        FakePrefectureAreaSource(PrefectureArea... areas) {
            this.areas = new ArrayList<>(List.of(areas));
        }

        @Override
        public List<PrefectureArea> loadAll() {
            loads++;
            return areas;
        }
    }

    private static PrefectureArea area(
            String code, @Nullable String areaName, double west, double south, double east, double north) {
        List<Coordinates> ring = List.of(
                new Coordinates(south, west),
                new Coordinates(south, east),
                new Coordinates(north, east),
                new Coordinates(north, west),
                new Coordinates(south, west));
        return new PrefectureArea(code, "県" + code, areaName, List.of(new GeoPolygon(List.of(ring))));
    }

    private final PrefectureArea kanagawa = area("14", null, 139.0, 35.1, 139.8, 35.7);
    private final PrefectureArea tokyo = area("13", null, 138.9, 35.5, 139.9, 35.9);
    private final PrefectureArea ogasawara = area("13", "小笠原諸島", 142.0, 26.5, 142.3, 27.8);

    @Test
    void 現在地を含む区域の範囲を返す() {
        FindInitialMapExtentService service =
                new FindInitialMapExtentService(new FakePrefectureAreaSource(kanagawa, ogasawara, tokyo));

        assertThat(service.findInitialMapExtent(new Coordinates(27.1, 142.2)))
                .contains(new MapExtent(26.5, 142.0, 27.8, 142.3));
        assertThat(service.findInitialMapExtent(new Coordinates(35.3, 139.5)))
                .contains(new MapExtent(35.1, 139.0, 35.7, 139.8));
    }

    @Test
    void どの区域も含まなければ空を返す() {
        FindInitialMapExtentService service =
                new FindInitialMapExtentService(new FakePrefectureAreaSource(kanagawa, tokyo));

        assertThat(service.findInitialMapExtent(new Coordinates(30.0, 135.0))).isEqualTo(Optional.empty());
    }

    @Test
    void 複数の区域が含むときは都道府県コードの小さい方の範囲を返す() {
        // 東京都（13）と神奈川県（14）は緯度 35.5〜35.7、経度 139.0〜139.8 で重なる。入れる順はコードの逆にする
        FindInitialMapExtentService service =
                new FindInitialMapExtentService(new FakePrefectureAreaSource(kanagawa, tokyo));

        assertThat(service.findInitialMapExtent(new Coordinates(35.6, 139.5))).contains(tokyo.extent());
    }

    @Test
    void 同じ都道府県で複数の区域が含むときは区域の名前のない区域を先に調べる() {
        PrefectureArea izu = area("13", "伊豆諸島", 139.0, 33.0, 140.0, 35.8);
        FindInitialMapExtentService service = new FindInitialMapExtentService(new FakePrefectureAreaSource(izu, tokyo));

        assertThat(service.findInitialMapExtent(new Coordinates(35.6, 139.5))).contains(tokyo.extent());
    }

    @Test
    void 同じ都道府県の名前のある区域は名前の順に調べる() {
        PrefectureArea later = area("13", "b", 139.0, 33.0, 140.0, 34.0);
        PrefectureArea earlier = area("13", "a", 139.2, 33.2, 139.8, 33.8);
        FindInitialMapExtentService service =
                new FindInitialMapExtentService(new FakePrefectureAreaSource(later, earlier));

        assertThat(service.findInitialMapExtent(new Coordinates(33.5, 139.5))).contains(earlier.extent());
    }

    @Test
    void 区域は生成時に1回だけ読み後から出力portの中身が変わっても影響しない() {
        FakePrefectureAreaSource source = new FakePrefectureAreaSource(kanagawa);
        FindInitialMapExtentService service = new FindInitialMapExtentService(source);

        source.areas.clear();
        service.findInitialMapExtent(new Coordinates(35.3, 139.5));
        Optional<MapExtent> found = service.findInitialMapExtent(new Coordinates(35.3, 139.5));

        assertThat(source.loads).isEqualTo(1);
        assertThat(found).contains(kanagawa.extent());
    }

    @Test
    void 区域が0件なら生成で失敗する() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new FindInitialMapExtentService(new FakePrefectureAreaSource()));
    }
}
