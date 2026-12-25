package com.letsgofishing.spots.adapter.out.boundary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.MapExtent;
import com.letsgofishing.spots.application.FindInitialMapExtentService;
import com.letsgofishing.spots.domain.PrefectureArea;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

/// 同梱した境界データを実際に読み、区域の分かれ方と代表的な地点の判定を確かめる（spot-registry 要件 9.3、9.6、design「境界データ（prefecture-areas.geojson）と作り方」）。
///
/// 海岸線が粗いので、海沿いの地点は `tools/prefecture-areas/build.sh` の確認と同じく内陸寄りの点を使う。
class GeoJsonPrefectureAreaSourceTest {

    private static final List<PrefectureArea> AREAS = new GeoJsonPrefectureAreaSource().loadAll();

    private static final FindInitialMapExtentService SERVICE = new FindInitialMapExtentService(() -> AREAS);

    @Test
    void 都道府県コードが01から47までそろう() {
        Set<String> codes = AREAS.stream().map(PrefectureArea::prefectureCode).collect(Collectors.toSet());

        assertThat(codes)
                .containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, 47)
                        .mapToObj(code -> "%02d".formatted(code))
                        .toList());
    }

    @Test
    void 東京都と鹿児島県と沖縄県は島々の区域に分かれほかは1区域() {
        Map<String, List<@Nullable String>> areaNamesByCode = AREAS.stream()
                .collect(Collectors.groupingBy(
                        PrefectureArea::prefectureCode,
                        Collectors.mapping(PrefectureArea::areaName, Collectors.toList())));

        assertThat(areaNamesByCode.get("13")).containsExactlyInAnyOrder(null, "伊豆諸島", "小笠原諸島");
        assertThat(areaNamesByCode.get("46")).containsExactlyInAnyOrder(null, "トカラ列島・奄美群島");
        assertThat(areaNamesByCode.get("47")).containsExactlyInAnyOrder("沖縄諸島", "宮古・八重山諸島", "大東諸島");
        assertThat(areaNamesByCode).allSatisfy((code, names) -> {
            if (!Set.of("13", "46", "47").contains(code)) {
                assertThat(names).as(code).containsExactly((String) null);
            }
        });
        assertThat(AREAS).hasSize(44 + 3 + 2 + 3);
    }

    @Test
    void 都道府県名はコードに対応する() {
        assertThat(AREAS)
                .filteredOn(area -> area.prefectureCode().equals("13"))
                .allSatisfy(area -> assertThat(area.prefectureName()).isEqualTo("東京都"));
        assertThat(AREAS)
                .filteredOn(area -> area.prefectureCode().equals("01"))
                .singleElement()
                .satisfies(area -> assertThat(area.prefectureName()).isEqualTo("北海道"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "札幌, 43.064, 141.347, 01,",
        "青森, 40.824, 140.740, 02,",
        "盛岡, 39.704, 141.153, 03,",
        "仙台, 38.269, 140.872, 04,",
        "秋田, 39.719, 140.102, 05,",
        "山形, 38.240, 140.364, 06,",
        "福島, 37.750, 140.468, 07,",
        "水戸, 36.342, 140.447, 08,",
        "宇都宮, 36.566, 139.884, 09,",
        "前橋, 36.391, 139.061, 10,",
        "さいたま, 35.857, 139.649, 11,",
        "千葉, 35.605, 140.123, 12,",
        "東京, 35.690, 139.692, 13,",
        "横浜, 35.448, 139.642, 14,",
        "新潟, 37.902, 139.023, 15,",
        "富山, 36.695, 137.211, 16,",
        "金沢, 36.594, 136.626, 17,",
        "福井, 36.065, 136.222, 18,",
        "甲府, 35.664, 138.568, 19,",
        "長野, 36.651, 138.181, 20,",
        "岐阜, 35.391, 136.722, 21,",
        "静岡, 34.977, 138.383, 22,",
        "名古屋, 35.180, 136.907, 23,",
        "津, 34.730, 136.509, 24,",
        "大津, 35.004, 135.868, 25,",
        "京都, 35.021, 135.756, 26,",
        "大阪, 34.686, 135.520, 27,",
        "神戸, 34.691, 135.183, 28,",
        "奈良, 34.685, 135.833, 29,",
        "和歌山, 34.226, 135.167, 30,",
        "鳥取, 35.504, 134.238, 31,",
        "松江, 35.472, 133.051, 32,",
        "岡山, 34.662, 133.935, 33,",
        "広島, 34.397, 132.460, 34,",
        "山口, 34.186, 131.471, 35,",
        "徳島, 34.066, 134.559, 36,",
        "高松, 34.340, 134.043, 37,",
        "松山, 33.842, 132.766, 38,",
        "高知, 33.560, 133.531, 39,",
        "福岡, 33.607, 130.418, 40,",
        "佐賀, 33.249, 130.299, 41,",
        "長崎, 32.745, 129.874, 42,",
        "熊本, 32.790, 130.742, 43,",
        "大分, 33.238, 131.613, 44,",
        "宮崎, 31.911, 131.424, 45,",
        "鹿児島, 31.58, 130.53, 46,",
        "那覇, 26.212, 127.681, 47, 沖縄諸島",
        "横須賀, 35.28, 139.67, 14,",
        "銚子, 35.73, 140.83, 12,",
        "八丈島, 33.11, 139.79, 13, 伊豆諸島",
        "父島, 27.07, 142.23, 13, 小笠原諸島",
        "奄美大島, 28.38, 129.49, 46, トカラ列島・奄美群島",
        "石垣島, 24.40, 124.18, 47, 宮古・八重山諸島",
        "南大東島, 25.85, 131.24, 47, 大東諸島",
    })
    void 代表的な地点は期待する区域に入り地図の範囲はその区域の全体になる(
            String place, double latitude, double longitude, String prefectureCode, @Nullable String areaName) {
        Coordinates point = new Coordinates(latitude, longitude);

        PrefectureArea expected = AREAS.stream()
                .filter(area -> area.prefectureCode().equals(prefectureCode))
                .filter(area -> Objects.equals(area.areaName(), areaName))
                .findFirst()
                .orElseThrow();

        assertThat(AREAS).filteredOn(area -> area.contains(point)).as(place).containsExactly(expected);
        assertThat(SERVICE.findInitialMapExtent(point)).as(place).contains(expected.extent());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "日本海の沖合, 39.0, 135.0",
        "太平洋の沖合（本州の南）, 30.0, 137.0",
        "太平洋の沖合（本州の東）, 33.0, 145.0",
        "ソウル, 37.566, 126.978",
    })
    void 海上と国外の地点はどの区域にも入らない(String place, double latitude, double longitude) {
        Coordinates point = new Coordinates(latitude, longitude);

        assertThat(AREAS).filteredOn(area -> area.contains(point)).as(place).isEmpty();
        assertThat(SERVICE.findInitialMapExtent(point)).as(place).isEmpty();
    }

    @Test
    void 同梱のファイルは1MB以下() throws IOException {
        assertThat(new ClassPathResource(GeoJsonPrefectureAreaSource.DEFAULT_LOCATION).contentLength())
                .isLessThanOrEqualTo(1024L * 1024L);
    }

    // --- 形が違う・読めないデータ ---

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not json",
                "[]",
                "{\"type\":\"Feature\",\"features\":[]}",
                "{\"type\":\"FeatureCollection\"}",
                "{\"type\":\"FeatureCollection\",\"features\":{}}",
                // 属性がない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"geometry\":" + SQUARE_POLYGON
                        + "}]}",
                // 都道府県コードが文字列でない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":"
                        + "{\"prefectureCode\":13,\"prefectureName\":\"東京都\",\"areaName\":null},\"geometry\":"
                        + SQUARE_POLYGON + "}]}",
                // 区域の名前が文字列でも null でもない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":"
                        + "{\"prefectureCode\":\"13\",\"prefectureName\":\"東京都\",\"areaName\":1},\"geometry\":"
                        + SQUARE_POLYGON + "}]}",
                // Polygon・MultiPolygon でない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"Point\",\"coordinates\":[139.7,35.7]}}]}",
                // 座標が数でない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":"
                        + "[[[\"a\",35],[140,35],[140,36],[139,36],[\"a\",35]]]}}]}",
                // 座標が [経度, 緯度] の 2 つでない
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[[139],[140],[141],[139]]]}}]}",
                // 緯度が範囲外
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":"
                        + "[[[139,95],[140,95],[140,96],[139,96],[139,95]]]}}]}",
                // 閉じていない環
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":"
                        + "[[[139,35],[140,35],[140,36],[139,36]]]}}]}",
                // MultiPolygon の多角形が 0 個
                "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":" + PROPERTIES
                        + ",\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":[]}}]}",
            })
    void 形が違うデータは読まずに失敗する(String json) {
        GeoJsonPrefectureAreaSource source =
                new GeoJsonPrefectureAreaSource(new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8)));

        assertThatIllegalStateException().isThrownBy(source::loadAll);
    }

    @Test
    void ファイルがなければ失敗する() {
        GeoJsonPrefectureAreaSource source =
                new GeoJsonPrefectureAreaSource(new ClassPathResource("spots/no-such-file.geojson"));

        assertThatIllegalStateException().isThrownBy(source::loadAll);
    }

    @Test
    void PolygonとMultiPolygonの地物を区域にする() {
        String json = "{\"type\":\"FeatureCollection\",\"features\":["
                + "{\"type\":\"Feature\",\"properties\":" + PROPERTIES + ",\"geometry\":" + SQUARE_POLYGON + "},"
                + "{\"type\":\"Feature\",\"properties\":"
                + "{\"prefectureCode\":\"13\",\"prefectureName\":\"東京都\",\"areaName\":\"小笠原諸島\"},"
                + "\"geometry\":{\"type\":\"MultiPolygon\",\"coordinates\":["
                + "[[[142.1,27.0],[142.3,27.0],[142.3,27.2],[142.1,27.2],[142.1,27.0]]],"
                + "[[[141.2,24.7],[141.4,24.7],[141.4,24.9],[141.2,24.9],[141.2,24.7]]]]}}]}";
        GeoJsonPrefectureAreaSource source =
                new GeoJsonPrefectureAreaSource(new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8)));

        List<PrefectureArea> areas = source.loadAll();

        assertThat(areas).hasSize(2);
        PrefectureArea mainland = areas.get(0);
        assertThat(mainland.prefectureCode()).isEqualTo("13");
        assertThat(mainland.prefectureName()).isEqualTo("東京都");
        assertThat(mainland.areaName()).isNull();
        assertThat(mainland.polygons()).hasSize(1);
        // 座標は [経度, 緯度] の順
        assertThat(mainland.extent()).isEqualTo(new MapExtent(35.0, 139.0, 36.0, 140.0));
        assertThat(mainland.contains(new Coordinates(35.5, 139.5))).isTrue();
        PrefectureArea islands = areas.get(1);
        assertThat(islands.areaName()).isEqualTo("小笠原諸島");
        assertThat(islands.polygons()).hasSize(2);
        assertThat(islands.contains(new Coordinates(24.8, 141.3))).isTrue();
    }

    private static final String PROPERTIES = "{\"prefectureCode\":\"13\",\"prefectureName\":\"東京都\",\"areaName\":null}";

    private static final String SQUARE_POLYGON = "{\"type\":\"Polygon\",\"coordinates\":"
            + "[[[139.0,35.0],[140.0,35.0],[140.0,36.0],[139.0,36.0],[139.0,35.0]]]}";
}
