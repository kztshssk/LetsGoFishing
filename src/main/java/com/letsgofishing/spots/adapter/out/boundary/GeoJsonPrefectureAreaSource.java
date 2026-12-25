package com.letsgofishing.spots.adapter.out.boundary;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.application.PrefectureAreaSource;
import com.letsgofishing.spots.domain.GeoPolygon;
import com.letsgofishing.spots.domain.PrefectureArea;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/// 同梱した境界データ（`classpath:spots/prefecture-areas.geojson`）を読む [PrefectureAreaSource] の実装（spot-registry design
/// 「GeoJsonPrefectureAreaSource（adapter/out/boundary）」）。
///
/// データは `tools/prefecture-areas/build.sh` で作る GeoJSON の `FeatureCollection` で、各 `Feature` が 1 つの都道府県の区域になる。
///
/// - `properties` は `prefectureCode`（文字列）、`prefectureName`（文字列）、`areaName`（文字列か `null`）
/// - `geometry` は `Polygon` か `MultiPolygon`。座標は [経度, 緯度] の順
///
/// 形が違う・読めないデータは黙って読み飛ばさず、[IllegalStateException] にする。ユースケースが起動時に読むので、データの欠落や壊れに起動の失敗で気づける。
@Component
public class GeoJsonPrefectureAreaSource implements PrefectureAreaSource {

    /// 同梱した境界データのクラスパス上の場所。
    static final String DEFAULT_LOCATION = "spots/prefecture-areas.geojson";

    /// アプリ全体の `JsonMapper` の設定に左右されないよう、木構造で読むだけの専用のものを持つ。
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final Resource resource;

    /// 同梱した境界データを読む。
    public GeoJsonPrefectureAreaSource() {
        this(new ClassPathResource(DEFAULT_LOCATION));
    }

    /// 指定した資源の GeoJSON を読む。テストで形の違うデータを与えるために使う。
    GeoJsonPrefectureAreaSource(Resource resource) {
        this.resource = Objects.requireNonNull(resource, "resource must not be null");
    }

    @Override
    public List<PrefectureArea> loadAll() {
        JsonNode collection = readTree();
        if (!"FeatureCollection".equals(textOf(collection, "type"))) {
            throw malformed("root type is not FeatureCollection");
        }
        List<PrefectureArea> areas = new ArrayList<>();
        int index = 0;
        for (JsonNode feature : arrayOf(collection, "features")) {
            areas.add(toArea(feature, index++));
        }
        return List.copyOf(areas);
    }

    private JsonNode readTree() {
        try (InputStream in = resource.getInputStream()) {
            return MAPPER.readTree(in);
        } catch (IOException | JacksonException e) {
            throw new IllegalStateException("cannot read prefecture areas: " + resource.getDescription(), e);
        }
    }

    private PrefectureArea toArea(JsonNode feature, int index) {
        try {
            JsonNode properties = objectOf(feature, "properties");
            JsonNode geometry = objectOf(feature, "geometry");
            String prefectureCode = textOf(properties, "prefectureCode");
            String prefectureName = textOf(properties, "prefectureName");
            if (prefectureCode == null || prefectureName == null) {
                throw malformed("prefectureCode and prefectureName must be strings");
            }
            return new PrefectureArea(prefectureCode, prefectureName, areaNameOf(properties), polygonsOf(geometry));
        } catch (IllegalArgumentException | IllegalStateException e) {
            // ドメインの不変条件（閉じていない環、範囲外の座標など）の違反も、データの形の誤りとして起動を失敗させる
            throw new IllegalStateException("malformed prefecture area at features[" + index + "]", e);
        }
    }

    private static @Nullable String areaNameOf(JsonNode properties) {
        JsonNode areaName = properties.optional("areaName").orElse(null);
        if (areaName == null || areaName.isNull()) {
            return null;
        }
        if (!areaName.isString()) {
            throw malformed("areaName must be a string or null");
        }
        return areaName.stringValue();
    }

    private static List<GeoPolygon> polygonsOf(JsonNode geometry) {
        String type = textOf(geometry, "type");
        JsonNode coordinates = arrayOf(geometry, "coordinates");
        if ("Polygon".equals(type)) {
            return List.of(polygonOf(coordinates));
        }
        if ("MultiPolygon".equals(type)) {
            List<GeoPolygon> polygons = new ArrayList<>();
            for (JsonNode polygon : coordinates) {
                polygons.add(polygonOf(requireArray(polygon)));
            }
            return List.copyOf(polygons);
        }
        throw malformed("geometry type must be Polygon or MultiPolygon: " + type);
    }

    private static GeoPolygon polygonOf(JsonNode rings) {
        List<List<Coordinates>> result = new ArrayList<>();
        for (JsonNode ring : rings) {
            List<Coordinates> points = new ArrayList<>();
            for (JsonNode position : requireArray(ring)) {
                points.add(coordinatesOf(position));
            }
            result.add(points);
        }
        return new GeoPolygon(result);
    }

    /// GeoJSON の位置（[経度, 緯度]）を緯度・経度にする。
    private static Coordinates coordinatesOf(JsonNode position) {
        if (!position.isArray()
                || position.size() != 2
                || !position.get(0).isNumber()
                || !position.get(1).isNumber()) {
            throw malformed("position must be [longitude, latitude]");
        }
        return new Coordinates(position.get(1).doubleValue(), position.get(0).doubleValue());
    }

    private static @Nullable String textOf(JsonNode node, String name) {
        return node.optional(name)
                .filter(JsonNode::isString)
                .map(JsonNode::stringValue)
                .orElse(null);
    }

    private static JsonNode objectOf(JsonNode node, String name) {
        return node.optional(name)
                .filter(JsonNode::isObject)
                .orElseThrow(() -> malformed("'" + name + "' must be an object"));
    }

    private static JsonNode arrayOf(JsonNode node, String name) {
        return node.optional(name)
                .filter(JsonNode::isArray)
                .orElseThrow(() -> malformed("'" + name + "' must be an array"));
    }

    private static JsonNode requireArray(JsonNode node) {
        if (!node.isArray()) {
            throw malformed("coordinates must be nested arrays");
        }
        return node;
    }

    private static IllegalStateException malformed(String reason) {
        return new IllegalStateException("malformed prefecture areas GeoJSON: " + reason);
    }
}
