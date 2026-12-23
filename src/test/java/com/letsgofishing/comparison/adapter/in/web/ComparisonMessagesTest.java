package com.letsgofishing.comparison.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.CompassPoint;
import com.letsgofishing.comparison.DataKind;
import com.letsgofishing.comparison.ScoringItem;
import com.letsgofishing.comparison.SelectionField;
import com.letsgofishing.comparison.SourceProblem;
import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TideDatum;
import com.letsgofishing.comparison.TideMovement;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.TimeInterval;
import com.letsgofishing.comparison.TimeRange;
import com.letsgofishing.comparison.WindRelation;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/// 比較画面の文言の検査。画面に出す列挙の全値と、天気コードの 29 個に文言がある（spot-comparison 要件 3.1〜3.3、
/// design「画面の構成」の天気の表示名の表）。
class ComparisonMessagesTest {

    /// design の天気の表示名の表にある天気コード。
    static final List<Integer> WEATHER_CODES = List.of(
            0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 97,
            99);

    static Properties messages;

    @BeforeAll
    static void loadMessages() throws IOException {
        messages = new Properties();
        try (InputStream in = ComparisonMessagesTest.class.getResourceAsStream("/i18n/comparison.properties")) {
            assertThat(in).isNotNull();
            messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    static Stream<Arguments> enumKeys() {
        return Stream.of(
                        keys("comparison.spot-type.", SpotType.values()),
                        keys("comparison.tide-phase.", TidePhase.values()),
                        keys("comparison.tide-datum.", TideDatum.values()),
                        keys("comparison.data-kind.", DataKind.values()),
                        keys("comparison.source-problem.", SourceProblem.values()),
                        keys("comparison.compass-point.", CompassPoint.values()),
                        keys("comparison.wind-relation.", WindRelation.values()),
                        keys("comparison.tide-movement.", TideMovement.values()),
                        keys("comparison.scoring-item.", ScoringItem.values()),
                        keys("comparison.time-interval.", TimeInterval.values()),
                        keys("comparison.time-range.", TimeRange.values()),
                        keys("comparison.selection.field.", SelectionField.values()),
                        keys("comparison.day-of-week.", DayOfWeek.values()))
                .flatMap(s -> s)
                .map(Arguments::of);
    }

    private static Stream<String> keys(String prefix, Enum<?>[] values) {
        return Arrays.stream(values).map(value -> prefix + value.name());
    }

    @ParameterizedTest
    @MethodSource("enumKeys")
    void 列挙の値に表示名がある(String key) {
        assertThat(messages.getProperty(key)).as(key).isNotBlank();
    }

    @Test
    void 天気コードの29個に表示名があり表の外のコードには表示名がない() {
        assertThat(WEATHER_CODES).hasSize(29);
        for (int code : WEATHER_CODES) {
            assertThat(messages.getProperty("comparison.weather-code." + code))
                    .as("天気コード %d", code)
                    .isNotBlank();
        }
        assertThat(messages.stringPropertyNames().stream().filter(key -> key.startsWith("comparison.weather-code.")))
                .hasSize(WEATHER_CODES.size());
    }

    @Test
    void 天気コードの表示名はdesignの表のとおり() {
        assertThat(messages.getProperty("comparison.weather-code.0")).isEqualTo("快晴");
        assertThat(messages.getProperty("comparison.weather-code.61")).isEqualTo("小雨");
        assertThat(messages.getProperty("comparison.weather-code.96")).isEqualTo("ひょうを伴う雷雨");
        assertThat(messages.getProperty("comparison.weather-code.97")).isEqualTo("激しい雷雨");
        assertThat(messages.getProperty("comparison.weather-code.99")).isEqualTo("強いひょうを伴う雷雨");
    }
}
