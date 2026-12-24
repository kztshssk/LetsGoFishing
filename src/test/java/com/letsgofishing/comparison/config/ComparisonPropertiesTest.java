package com.letsgofishing.comparison.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.TidePhase;
import com.letsgofishing.comparison.domain.DisplaySettings;
import com.letsgofishing.comparison.domain.ScoringParameters;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import com.letsgofishing.comparison.domain.ThresholdScale;
import com.letsgofishing.comparison.domain.ThresholdScale.Threshold;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.diagnostics.FailureAnalyzer;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.core.io.support.SpringFactoriesLoader.ArgumentResolver;

/// `letsgofishing.comparison.*` の既定値と起動時の検証（spot-comparison 要件 9.1〜9.6、design「ComparisonProperties」）。DB は使わない。
class ComparisonPropertiesTest {

    private static final String PREFIX = "letsgofishing.comparison.";

    /// design の表の既定値。`application.yml` を読まない実行で、必須の項目を 1 つずつ欠くための元にする。
    private static final List<String> DESIGN_DEFAULTS = List.of(
            "display.max-spots=10",
            "display.daytime-start=05:00",
            "display.daytime-end=19:00",
            "display.max-concurrent-requests=3",
            "scoring.base-score=50",
            "scoring.wind-speed.thresholds[0].below=3",
            "scoring.wind-speed.thresholds[0].points=15",
            "scoring.wind-speed.thresholds[1].below=5",
            "scoring.wind-speed.thresholds[1].points=5",
            "scoring.wind-speed.thresholds[2].below=7",
            "scoring.wind-speed.thresholds[2].points=-5",
            "scoring.wind-speed.thresholds[3].below=10",
            "scoring.wind-speed.thresholds[3].points=-20",
            "scoring.wind-speed.points-at-or-above=-35",
            "scoring.wind-direction.head-wind-within-deg=45",
            "scoring.wind-direction.tail-wind-within-deg=45",
            "scoring.wind-direction.head-wind-points=-10",
            "scoring.wind-direction.tail-wind-points=5",
            "scoring.wind-direction.min-wind-speed-ms=3",
            "scoring.wind-direction.spot-type-weights.breakwater=1.0",
            "scoring.wind-direction.spot-type-weights.rocky=1.5",
            "scoring.wind-direction.spot-type-weights.surf=1.5",
            "scoring.wave-height.breakwater.thresholds[0].below=0.5",
            "scoring.wave-height.breakwater.thresholds[0].points=10",
            "scoring.wave-height.breakwater.thresholds[1].below=1.0",
            "scoring.wave-height.breakwater.thresholds[1].points=5",
            "scoring.wave-height.breakwater.thresholds[2].below=1.5",
            "scoring.wave-height.breakwater.thresholds[2].points=-5",
            "scoring.wave-height.breakwater.thresholds[3].below=2.5",
            "scoring.wave-height.breakwater.thresholds[3].points=-20",
            "scoring.wave-height.breakwater.points-at-or-above=-40",
            "scoring.wave-height.rocky.thresholds[0].below=0.5",
            "scoring.wave-height.rocky.thresholds[0].points=10",
            "scoring.wave-height.rocky.thresholds[1].below=1.0",
            "scoring.wave-height.rocky.thresholds[1].points=0",
            "scoring.wave-height.rocky.thresholds[2].below=1.5",
            "scoring.wave-height.rocky.thresholds[2].points=-15",
            "scoring.wave-height.rocky.thresholds[3].below=2.0",
            "scoring.wave-height.rocky.thresholds[3].points=-30",
            "scoring.wave-height.rocky.points-at-or-above=-50",
            "scoring.wave-height.surf.thresholds[0].below=0.5",
            "scoring.wave-height.surf.thresholds[0].points=0",
            "scoring.wave-height.surf.thresholds[1].below=1.0",
            "scoring.wave-height.surf.thresholds[1].points=5",
            "scoring.wave-height.surf.thresholds[2].below=1.5",
            "scoring.wave-height.surf.thresholds[2].points=0",
            "scoring.wave-height.surf.thresholds[3].below=2.0",
            "scoring.wave-height.surf.thresholds[3].points=-15",
            "scoring.wave-height.surf.points-at-or-above=-35",
            "scoring.precipitation.thresholds[0].below=0.1",
            "scoring.precipitation.thresholds[0].points=0",
            "scoring.precipitation.thresholds[1].below=1",
            "scoring.precipitation.thresholds[1].points=-5",
            "scoring.precipitation.thresholds[2].below=3",
            "scoring.precipitation.thresholds[2].points=-15",
            "scoring.precipitation.points-at-or-above=-30",
            "scoring.moving-tide.window=1h",
            "scoring.moving-tide.points=10",
            "scoring.tide-phase-points.ooshio=10",
            "scoring.tide-phase-points.nakashio=5",
            "scoring.tide-phase-points.koshio=-5",
            "scoring.tide-phase-points.nagashio=-10",
            "scoring.tide-phase-points.wakashio=-5",
            "scoring.mazume.window=1h",
            "scoring.mazume.points=10");

    /// 組み立てのクラス（`ComparisonConfig`）は別のタスクで作るので、ここでは設定だけを有効にする。
    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ComparisonProperties.class)
    static class PropertiesOnly {}

    /// 設定ファイル（`application.yml`）を読まない実行。
    private final ApplicationContextRunner bare =
            new ApplicationContextRunner().withUserConfiguration(PropertiesOnly.class);

    /// 同梱の `application.yml`（と、そこから取り込む運用者の設定ファイル）を読む実行。
    private final ApplicationContextRunner withApplicationYml =
            bare.withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void 同梱の既定値で起動しdesignの表の値になる() {
        withApplicationYml.run(context -> {
            assertThat(context).hasNotFailed();
            ComparisonProperties properties = context.getBean(ComparisonProperties.class);
            assertThat(properties.toScoringParameters()).isEqualTo(expectedScoringParameters());
            assertThat(properties.toDisplaySettings())
                    .isEqualTo(new DisplaySettings(10, LocalTime.of(5, 0), LocalTime.of(19, 0), 3));
        });
    }

    @Test
    void designの表の値だけで起動し同梱の既定値と一致する() {
        bare.withPropertyValues(withPrefix(DESIGN_DEFAULTS)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ComparisonProperties.class).toScoringParameters())
                    .isEqualTo(expectedScoringParameters());
        });
    }

    @Test
    void 設定がひとつもなければ起動しない() {
        bare.run(context -> assertFailsNaming(context, PREFIX + "display", PREFIX + "scoring"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "display.max-spots",
                "display.daytime-start",
                "display.daytime-end",
                "display.max-concurrent-requests",
                "scoring.base-score",
                "scoring.wind-speed.points-at-or-above",
                "scoring.wind-speed.thresholds[1].below",
                "scoring.wind-speed.thresholds[2].points",
                "scoring.wind-direction.head-wind-within-deg",
                "scoring.wind-direction.tail-wind-points",
                "scoring.wind-direction.min-wind-speed-ms",
                "scoring.precipitation.points-at-or-above",
                "scoring.moving-tide.window",
                "scoring.moving-tide.points",
                "scoring.mazume.window",
                "scoring.mazume.points"
            })
    void 必須の項目が欠けると起動せず項目名を示す(String key) {
        bare.withPropertyValues(withPrefix(without(key))).run(context -> assertFailsNaming(context, PREFIX + key));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "scoring.wind-direction.spot-type-weights.breakwater",
                "scoring.wind-direction.spot-type-weights.surf",
                "scoring.wave-height.rocky",
                "scoring.wave-height.surf",
                "scoring.tide-phase-points.ooshio",
                "scoring.tide-phase-points.wakashio"
            })
    void 種別や潮回りの値が欠けると起動せず項目名を示す(String key) {
        bare.withPropertyValues(withPrefix(without(key))).run(context -> assertFailsNaming(context, PREFIX + key));
    }

    @ParameterizedTest
    @CsvSource({
        "display.max-spots, many",
        "display.daytime-start, 5時",
        "display.max-concurrent-requests, 2.5",
        "scoring.base-score, fifty",
        "scoring.wind-speed.thresholds[0].below, three",
        "scoring.wind-direction.spot-type-weights.rocky, heavy",
        "scoring.moving-tide.window, abc",
        "scoring.tide-phase-points.koshio, low"
    })
    void 型が誤っていると起動せず項目名を示す(String key, String value) {
        withApplicationYml
                .withPropertyValues(overriding(key + "=" + value))
                .run(context -> assertFailsNaming(context, PREFIX + key));
    }

    @ParameterizedTest
    @CsvSource({
        "display.max-spots, 0",
        "display.max-spots, 51",
        "display.max-concurrent-requests, 0",
        "display.max-concurrent-requests, 11",
        "scoring.base-score, -1",
        "scoring.base-score, 101",
        "scoring.wind-speed.thresholds[0].below, 0",
        "scoring.precipitation.thresholds[0].below, -1",
        "scoring.wave-height.breakwater.thresholds[0].below, 0",
        "scoring.wind-direction.head-wind-within-deg, -1",
        "scoring.wind-direction.head-wind-within-deg, 181",
        "scoring.wind-direction.tail-wind-within-deg, -1",
        "scoring.wind-direction.tail-wind-within-deg, 181",
        "scoring.wind-direction.head-wind-points, 1",
        "scoring.wind-direction.tail-wind-points, -1",
        "scoring.wind-direction.min-wind-speed-ms, -0.1",
        "scoring.wind-direction.spot-type-weights.surf, -0.5",
        "scoring.moving-tide.window, 0s",
        "scoring.moving-tide.window, 361m",
        "scoring.moving-tide.points, -1",
        "scoring.mazume.window, -1h",
        "scoring.mazume.window, 7h",
        "scoring.mazume.points, -1"
    })
    void 範囲外の値なら起動せず項目名を示す(String key, String value) {
        withApplicationYml
                .withPropertyValues(overriding(key + "=" + value))
                .run(context -> assertFailsNaming(context, PREFIX + key));
    }

    @ParameterizedTest
    @CsvSource({
        "scoring.wind-speed.thresholds[3].below, Infinity",
        "scoring.wind-speed.thresholds[0].below, NaN",
        "scoring.precipitation.thresholds[2].below, Infinity",
        "scoring.wave-height.surf.thresholds[3].below, Infinity",
        "scoring.wind-direction.min-wind-speed-ms, Infinity",
        "scoring.wind-direction.min-wind-speed-ms, NaN",
        "scoring.wind-direction.spot-type-weights.breakwater, Infinity",
        "scoring.wind-direction.spot-type-weights.rocky, NaN",
        "scoring.wind-direction.spot-type-weights.surf, Infinity"
    })
    void 有限でない値なら起動せず項目名を示す(String key, String value) {
        withApplicationYml
                .withPropertyValues(overriding(key + "=" + value))
                .run(context -> assertFailsNaming(context, PREFIX + key));
    }

    @Test
    void 段が1つだけでもしきい値が有限でなければ起動しない() {
        withApplicationYml
                .withPropertyValues(
                        PREFIX + "scoring.precipitation.thresholds[0].below=NaN",
                        PREFIX + "scoring.precipitation.thresholds[0].points=0")
                .run(context -> assertFailsNaming(context, PREFIX + "scoring.precipitation.thresholds[0].below"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "display.max-spots=1",
                "display.max-spots=50",
                "display.max-concurrent-requests=1",
                "display.max-concurrent-requests=10",
                "scoring.base-score=0",
                "scoring.base-score=100",
                "scoring.wind-direction.head-wind-within-deg=0",
                "scoring.wind-direction.head-wind-points=0",
                "scoring.wind-direction.tail-wind-points=0",
                "scoring.wind-direction.min-wind-speed-ms=0",
                "scoring.wind-direction.spot-type-weights.rocky=0",
                "scoring.moving-tide.window=6h",
                "scoring.moving-tide.points=0",
                "scoring.mazume.window=1m",
                "scoring.tide-phase-points.ooshio=-100"
            })
    void 範囲の境目の値なら起動する(String property) {
        withApplicationYml
                .withPropertyValues(overriding(property))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void 向かい風と追い風の角度の合計が180度なら起動する() {
        withApplicationYml
                .withPropertyValues(
                        PREFIX + "scoring.wind-direction.head-wind-within-deg=90",
                        PREFIX + "scoring.wind-direction.tail-wind-within-deg=90")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void 向かい風と追い風の角度の合計が180度を超えると起動せず項目名を示す() {
        withApplicationYml
                .withPropertyValues(
                        PREFIX + "scoring.wind-direction.head-wind-within-deg=100",
                        PREFIX + "scoring.wind-direction.tail-wind-within-deg=81")
                .run(context -> assertFailsNaming(context, PREFIX + "scoring.wind-direction"));
    }

    @ParameterizedTest
    @CsvSource({
        "scoring.wind-speed, thresholds[1].below=3",
        "scoring.wind-speed, thresholds[3].below=6",
        "scoring.wave-height.surf, thresholds[2].below=0.8",
        "scoring.precipitation, thresholds[1].below=0.1"
    })
    void しきい値が昇順でなければ起動せず項目名を示す(String scale, String property) {
        withApplicationYml
                .withPropertyValues(overriding(scale + "." + property))
                .run(context -> assertFailsNaming(context, PREFIX + scale));
    }

    @ParameterizedTest
    @CsvSource({
        "scoring.wind-speed, thresholds[1].points=20",
        "scoring.wind-speed, points-at-or-above=-19",
        "scoring.precipitation, thresholds[0].points=-6",
        "scoring.precipitation, points-at-or-above=0"
    })
    void 風速と降水量の点数が値とともに増えると起動せず項目名を示す(String scale, String property) {
        withApplicationYml
                .withPropertyValues(overriding(scale + "." + property))
                .run(context -> assertFailsNaming(context, PREFIX + scale));
    }

    @Test
    void 有義波高の点数は値とともに増えてもよい() {
        // サーフは既定値で 0.5 m 未満より 1.0 m 未満の方が高い（design「ComparisonProperties」の表）
        withApplicationYml
                .withPropertyValues(overriding("scoring.wave-height.rocky.thresholds[1].points=20"))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @CsvSource({"19:00, 19:00", "20:00, 19:00", "05:00, 04:59"})
    void 日中の開始が終了より前でなければ起動せず項目名を示す(String start, String end) {
        withApplicationYml
                .withPropertyValues(PREFIX + "display.daytime-start=" + start, PREFIX + "display.daytime-end=" + end)
                .run(context -> assertFailsNaming(context, PREFIX + "display"));
    }

    @ParameterizedTest
    @CsvSource({"07:00, 08:00", "07:10, 07:50", "22:00, 23:59"})
    void 日中に列がない表示間隔があれば起動せず日中の開始と終了の項目名を示す(String start, String end) {
        withApplicationYml
                .withPropertyValues(PREFIX + "display.daytime-start=" + start, PREFIX + "display.daytime-end=" + end)
                .run(context -> assertFailsNaming(
                        context, PREFIX + "display.daytimeSlotForEveryInterval", "daytime-start", "daytime-end"));
    }

    @ParameterizedTest
    @CsvSource({"08:30, 09:00", "09:00, 09:30"})
    void どの表示間隔でも日中の境目に列があれば起動する(String start, String end) {
        withApplicationYml
                .withPropertyValues(PREFIX + "display.daytime-start=" + start, PREFIX + "display.daytime-end=" + end)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @CsvSource({"19:00, 19:00", "20:00, 19:00", "05:00, 04:59"})
    void 日中の開始が終了より前でなければ開始と終了の順の誤りだけを示す(String start, String end) {
        withApplicationYml
                .withPropertyValues(PREFIX + "display.daytime-start=" + start, PREFIX + "display.daytime-end=" + end)
                .run(context -> {
                    assertFailsNaming(context, PREFIX + "display.daytimeStartBeforeEnd");
                    assertThat(failureReport(context.getStartupFailure()))
                            .doesNotContain("daytimeSlotForEveryInterval");
                });
    }

    @Test
    void 運用者の設定ファイルがあればその値が同梱の既定値より優先される(@TempDir Path dir) throws IOException {
        Path operatorFile = dir.resolve("comparison.yml");
        Files.writeString(operatorFile, """
                letsgofishing:
                  comparison:
                    display:
                      max-spots: 20
                      daytime-start: "06:30"
                    scoring:
                      base-score: 40
                      wind-speed:
                        thresholds:
                          - below: 4
                            points: 10
                        points-at-or-above: -10
                      tide-phase-points:
                        ooshio: 20
                """);
        bare.withInitializer(operatorFileAt(operatorFile))
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ComparisonProperties properties = context.getBean(ComparisonProperties.class);
                    assertThat(properties.toDisplaySettings())
                            .isEqualTo(new DisplaySettings(20, LocalTime.of(6, 30), LocalTime.of(19, 0), 3));
                    ScoringParameters scoring = properties.toScoringParameters();
                    assertThat(scoring.baseScore()).isEqualTo(40);
                    // リストは丸ごと置き換わる
                    assertThat(scoring.windSpeedMs()).isEqualTo(new ThresholdScale(List.of(new Threshold(4, 10)), -10));
                    assertThat(scoring.tidePhasePoints())
                            .containsEntry(TidePhase.OOSHIO, 20)
                            .containsEntry(TidePhase.NAKASHIO, 5);
                    assertThat(scoring.precipitationMm())
                            .isEqualTo(expectedScoringParameters().precipitationMm());
                });
    }

    @Test
    void 運用者の設定ファイルが誤っていれば起動せず項目名を示す(@TempDir Path dir) throws IOException {
        Path operatorFile = dir.resolve("comparison.yml");
        Files.writeString(operatorFile, """
                letsgofishing:
                  comparison:
                    scoring:
                      wind-speed:
                        thresholds:
                          - below: 5
                            points: 10
                          - below: 3
                            points: 0
                """);
        bare.withInitializer(operatorFileAt(operatorFile))
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .run(context -> assertFailsNaming(context, PREFIX + "scoring.wind-speed"));
    }

    /// `application.yml` が取り込む運用者の設定ファイル（`./config/comparison.yml`）の読み先を、テストの一時ファイルに差し替える。
    /// 作業ディレクトリの `config/` を書き換えないため（並行して動くほかのテストに影響させない）。
    private static ApplicationContextInitializer<ConfigurableApplicationContext> operatorFileAt(Path file) {
        return context -> context.addProtocolResolver((location, loader) -> {
            String normalized = location.replace('\\', '/');
            return normalized.startsWith("file:") && normalized.endsWith("config/comparison.yml")
                    ? new FileSystemResource(file)
                    : null;
        });
    }

    /// 起動が失敗し、Spring Boot が起動時に出すエラーの報告に項目名が出ることを確かめる。
    ///
    /// 報告は Spring Boot の FailureAnalyzer が作る。検証の誤り（欠落・範囲外・順序）は項目を Java の名前の形
    /// （`letsgofishing.comparison.display.maxSpots`）で、変換の誤り（型）は設定キーの形（`...display.max-spots`）で示すので、
    /// どちらかの形で出ればよい。
    private static void assertFailsNaming(AssertableApplicationContext context, String... names) {
        assertThat(context).hasFailed();
        String report = failureReport(context.getStartupFailure());
        for (String name : names) {
            assertThat(report.contains(name) || report.contains(camelCase(name)))
                    .as("起動時のエラーの報告に %s が出る:%n%s", name, report)
                    .isTrue();
        }
    }

    /// Spring Boot の起動の失敗の報告（`APPLICATION FAILED TO START` の Description）を、登録された FailureAnalyzer で作る。
    private static String failureReport(Throwable failure) {
        List<FailureAnalyzer> analyzers = SpringFactoriesLoader.forDefaultResourceLocation(
                        ComparisonPropertiesTest.class.getClassLoader())
                .load(FailureAnalyzer.class, ArgumentResolver.none(), (type, name, error) -> {
                    // 引数（BeanFactory など）のいる FailureAnalyzer は、設定の誤りの報告に関わらないので使わない
                });
        for (FailureAnalyzer analyzer : analyzers) {
            FailureAnalysis analysis = analyzer.analyze(failure);
            if (analysis != null) {
                return analysis.getDescription();
            }
        }
        throw new AssertionError("起動の失敗を報告する FailureAnalyzer がありません", failure);
    }

    /// 設定キーの形（`wind-direction.spot-type-weights`）を Java の名前の形（`windDirection.spotTypeWeights`）にする。
    private static String camelCase(String key) {
        return Pattern.compile("-([a-z])")
                .matcher(key)
                .replaceAll(match -> match.group(1).toUpperCase(Locale.ROOT));
    }

    /// 同梱の既定値に重ねる値。しきい値の段（リスト）は設定ファイルをまたいで混ざらず丸ごと置き換わるので、
    /// 段の値を変えるときは、その段の並び全体を既定値から写して 1 つだけ値を変える。
    private static String[] overriding(String property) {
        String key = property.substring(0, property.indexOf('='));
        int list = key.indexOf("thresholds[");
        if (list < 0) {
            return new String[] {PREFIX + property};
        }
        String listKey = key.substring(0, list + "thresholds".length());
        List<String> properties = new ArrayList<>();
        properties.add(property);
        for (String defaultProperty : DESIGN_DEFAULTS) {
            String defaultKey = defaultProperty.substring(0, defaultProperty.indexOf('='));
            if (defaultKey.startsWith(listKey + "[") && !defaultKey.equals(key)) {
                properties.add(defaultProperty);
            }
        }
        return withPrefix(properties);
    }

    private static String[] withPrefix(List<String> properties) {
        return properties.stream().map(property -> PREFIX + property).toArray(String[]::new);
    }

    /// 既定値から、キーそのものと、その下のキーを除く。
    private static List<String> without(String key) {
        List<String> properties = new ArrayList<>();
        for (String property : DESIGN_DEFAULTS) {
            String propertyKey = property.substring(0, property.indexOf('='));
            if (!propertyKey.equals(key) && !propertyKey.startsWith(key + ".")) {
                properties.add(property);
            }
        }
        assertThat(properties).as("除くキーが既定値にある").hasSizeLessThan(DESIGN_DEFAULTS.size());
        return properties;
    }

    private static ScoringParameters expectedScoringParameters() {
        return new ScoringParameters(
                50,
                scale(-35, 3, 15, 5, 5, 7, -5, 10, -20),
                new WindDirectionScoring(
                        45, 45, -10, 5, 3.0, Map.of(SpotType.BREAKWATER, 1.0, SpotType.ROCKY, 1.5, SpotType.SURF, 1.5)),
                Map.of(
                        SpotType.BREAKWATER, scale(-40, 0.5, 10, 1.0, 5, 1.5, -5, 2.5, -20),
                        SpotType.ROCKY, scale(-50, 0.5, 10, 1.0, 0, 1.5, -15, 2.0, -30),
                        SpotType.SURF, scale(-35, 0.5, 0, 1.0, 5, 1.5, 0, 2.0, -15)),
                scale(-30, 0.1, 0, 1, -5, 3, -15),
                Duration.ofHours(1),
                10,
                Map.of(
                        TidePhase.OOSHIO, 10,
                        TidePhase.NAKASHIO, 5,
                        TidePhase.KOSHIO, -5,
                        TidePhase.NAGASHIO, -10,
                        TidePhase.WAKASHIO, -5),
                Duration.ofHours(1),
                10);
    }

    /// `below, points` の組を並べたしきい値の段。
    private static ThresholdScale scale(int pointsAtOrAbove, double... belowAndPoints) {
        List<Threshold> thresholds = new ArrayList<>();
        for (int i = 0; i < belowAndPoints.length; i += 2) {
            thresholds.add(new Threshold(belowAndPoints[i], (int) belowAndPoints[i + 1]));
        }
        return new ThresholdScale(thresholds, pointsAtOrAbove);
    }
}
