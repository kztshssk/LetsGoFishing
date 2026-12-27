package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.glossary.Glossary.AvoidMatch;
import com.letsgofishing.glossary.Glossary.AvoidScope;
import com.letsgofishing.glossary.Glossary.AvoidTarget;
import com.letsgofishing.glossary.Glossary.AvoidedWord;
import com.letsgofishing.glossary.Glossary.CodeLocation;
import com.letsgofishing.glossary.Glossary.Exposure;
import com.letsgofishing.glossary.Glossary.GlossaryFile;
import com.letsgofishing.glossary.Glossary.LegacyName;
import com.letsgofishing.glossary.Glossary.Scope;
import com.letsgofishing.glossary.Glossary.Term;
import com.letsgofishing.glossary.Glossary.TermKind;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 用語集の Markdown の生成（{@link GlossaryMarkdownRenderer}）を、小さなモデルで確かめる。
 *
 * <p>根拠: ubiquitous-language 要件 1.7、1.9、2.1、2.4
 */
class GlossaryMarkdownRendererTest {

    private static final GlossaryFile CONDITIONS = new GlossaryFile(
            "conditions",
            "海の条件",
            "com.letsgofishing.conditions",
            List.of("marine-conditions"),
            new Scope(
                    List.of("com.letsgofishing.conditions"),
                    List.of("letsgofishing.conditions"),
                    List.of("forecast_cache")),
            List.of(
                    new Term(
                            "掲載なしの再確認を控える長さ",
                            "tideNotPublishedTtl",
                            "潮位表が掲載されていなかった地点・年を、もう一度問い合わせるまで待つ長さ",
                            TermKind.DURATION,
                            Exposure.OPERATIONAL,
                            List.of(
                                    new CodeLocation.ConfigKey("letsgofishing.conditions.tide-not-published-ttl"),
                                    new CodeLocation.JavaMember(
                                            "com.letsgofishing.conditions.config.ConditionsProperties",
                                            "tideNotPublishedTtl")),
                            List.of(
                                    new AvoidedWord(
                                            "not found",
                                            "「無い」のではなく「掲載されていない」",
                                            AvoidScope.CONTEXT,
                                            AvoidMatch.TOKENS,
                                            AvoidTarget.ANY),
                                    new AvoidedWord(
                                            "jma-tide", "古いソース名", AvoidScope.ALL, AvoidMatch.EXACT, AvoidTarget.ANY),
                                    new AvoidedWord(
                                            "station",
                                            "古いログのキー",
                                            AvoidScope.CONTEXT,
                                            AvoidMatch.EXACT,
                                            AvoidTarget.LOG_KEY)),
                            List.of(new LegacyName("lat_key", "DB の列"))),
                    new Term(
                            "再取得を控える期限",
                            "retryNotBefore",
                            "取得に失敗した後、次に取得してよい最初の時刻",
                            TermKind.INSTANT,
                            Exposure.INTERNAL,
                            List.of(new CodeLocation.DbObject("forecast_cache", "retry_not_before")),
                            List.of(),
                            List.of())));

    private static final GlossaryFile COMPARISON = new GlossaryFile(
            "comparison",
            "釣り場の比較",
            null,
            List.of("spot-comparison"),
            new Scope(List.of(), List.of(), List.of()),
            List.of(new Term(
                    "比較の候補",
                    null,
                    "比べる釣り場の集まり。定義に | を含む\n2 行目",
                    TermKind.CONCEPT,
                    Exposure.INTERNAL,
                    List.of(),
                    List.of(),
                    List.of())));

    @TempDir
    Path dir;

    @Test
    void 英語名が未定の用語は未定と表示する() {
        String markdown = GlossaryMarkdownRenderer.renderContext(COMPARISON);

        assertThat(markdown).contains("| 比較の候補 | 未定（spot-comparison の design で決める） |");
        assertThat(markdown).doesNotContain("null");
    }

    @Test
    void モジュールを持つコンテキストの英語名がない用語はコードに名前を持たないと表示する() {
        GlossaryFile spots = new GlossaryFile(
                "spots",
                "釣り場",
                "com.letsgofishing.spots",
                List.of("spot-registry"),
                new Scope(List.of("com.letsgofishing.spots"), List.of(), List.of("spot")),
                List.of(new Term(
                        "利用者",
                        null,
                        "釣り場を登録して見る人",
                        TermKind.CONCEPT,
                        Exposure.INTERNAL,
                        List.of(),
                        List.of(),
                        List.of())));

        String markdown = GlossaryMarkdownRenderer.renderContext(spots);

        assertThat(markdown).contains("| 利用者 | なし（コードに名前を持たない） |");
        assertThat(markdown).doesNotContain("未定").doesNotContain("null");
    }

    @Test
    void 用語の表に8項目をYAMLに書いた順に出す() {
        String markdown = GlossaryMarkdownRenderer.renderContext(CONDITIONS);

        assertThat(markdown)
                .startsWith("# 海の条件（conditions）\n")
                .contains("| 日本語 | 英語名 | 種類 | 定義 | 公開の範囲 | コード上の場所 | 使わない語 | 旧名 |")
                .contains("| 掲載なしの再確認を控える長さ | `tideNotPublishedTtl` | 期間 |")
                .contains("| 運用 |")
                .contains("`config:letsgofishing.conditions.tide-not-published-ttl`<br>"
                        + "`java:com.letsgofishing.conditions.config.ConditionsProperties#tideNotPublishedTtl`")
                .contains("`not found`：「無い」のではなく「掲載されていない」<br>`jma-tide`（完全一致・全体）：古いソース名"
                        + "<br>`station`（完全一致・ログのキーだけ）：古いログのキー")
                .contains("`lat_key`（DB の列）")
                .contains("| 再取得を控える期限 | `retryNotBefore` | 期限・時刻 |")
                .contains("marine-conditions")
                .contains("`com.letsgofishing.conditions`");
        assertThat(markdown.indexOf("掲載なしの再確認を控える長さ")).isLessThan(markdown.indexOf("再取得を控える期限"));
    }

    @Test
    void 表の中の縦棒と改行を表を崩さない形にする() {
        String markdown = GlossaryMarkdownRenderer.renderContext(COMPARISON);

        assertThat(markdown).contains("比べる釣り場の集まり。定義に \\| を含む<br>2 行目");
    }

    @Test
    void 改行はLFで末尾の改行は1つにする() {
        for (String markdown : List.of(
                GlossaryMarkdownRenderer.renderContext(CONDITIONS),
                GlossaryMarkdownRenderer.renderContext(COMPARISON),
                GlossaryMarkdownRenderer.renderIndex(List.of(COMPARISON, CONDITIONS)),
                GlossaryMarkdownRenderer.renderIndex(List.of()))) {
            assertThat(markdown).doesNotContain("\r").endsWith("\n").doesNotEndWith("\n\n");
        }
    }

    @Test
    void 同じ入力から同じ出力を作る() throws IOException {
        // YAML から読んだモデルを 2 回読み、別々に生成しても同じになる（生成日時などを入れない）
        Files.copy(Path.of("docs/glossary/schema.json"), dir.resolve("schema.json"));
        Files.writeString(dir.resolve("comparison.yaml"), """
                context: comparison
                title: 釣り場の比較
                module: null
                specs: [spot-comparison]
                scope: {packages: [], configPrefixes: [], tables: []}
                terms:
                  - ja: 比較の候補
                    en: null
                    definition: 比べる釣り場の集まり
                    kind: concept
                    exposure: internal
                    code: []
                    avoid: []
                    legacyNames: []
                """, StandardCharsets.UTF_8);

        Map<String, String> first = GlossaryMarkdownRenderer.renderAll(GlossaryLoader.loadAll(dir));
        Map<String, String> second = GlossaryMarkdownRenderer.renderAll(GlossaryLoader.loadAll(dir));

        assertThat(first).isEqualTo(second);
        assertThat(first).containsOnlyKeys("README.md", "comparison.md");
        assertThat(first.get("comparison.md")).contains("未定（spot-comparison の design で決める）");
    }

    @Test
    void 索引にコンテキストとspecとモジュールの対応の表を出す() {
        String index = GlossaryMarkdownRenderer.renderIndex(List.of(COMPARISON, CONDITIONS));

        assertThat(index)
                .contains("| コンテキスト | 表示名 | モジュール | spec | 用語の数 |")
                .contains(
                        "| [conditions](conditions.md) | 海の条件 | `com.letsgofishing.conditions` | marine-conditions | 2 |")
                .contains("| [comparison](comparison.md) | 釣り場の比較 | なし（コードを持たない） | spot-comparison | 1 |")
                .contains("| spec | コンテキスト |")
                .contains("| marine-conditions | [conditions](conditions.md) |")
                .contains("| spot-comparison | [comparison](comparison.md) |")
                .contains("./gradlew generateGlossaryDocs");
        // コンテキストの表は名前の順（入力の順によらない）
        assertThat(index.indexOf("[comparison](comparison.md) | 釣り場の比較"))
                .isLessThan(index.indexOf("[conditions](conditions.md) | 海の条件"));
    }

    @Test
    void 索引のspecの表は1つのspecが持つ複数のコンテキストを並べる() {
        GlossaryFile spots = new GlossaryFile(
                "spots",
                "釣り場",
                "com.letsgofishing.spots",
                List.of("spot-registry", "marine-conditions"),
                new Scope(List.of(), List.of(), List.of()),
                List.of());

        String index = GlossaryMarkdownRenderer.renderIndex(List.of(CONDITIONS, spots));

        assertThat(index)
                .contains("| marine-conditions | [conditions](conditions.md)、[spots](spots.md) |")
                .contains("| spot-registry | [spots](spots.md) |");
        assertThat(index.indexOf("| marine-conditions |")).isLessThan(index.indexOf("| spot-registry |"));
    }

    @Test
    void 用語集のファイルが無くても索引を作る() {
        Map<String, String> documents = GlossaryMarkdownRenderer.renderAll(List.of());

        assertThat(documents).containsOnlyKeys("README.md");
        assertThat(documents.get("README.md")).contains("用語集のファイルはまだありません");
    }

    @Test
    void コンテキストごとの文書と索引をファイル名で返す() {
        Map<String, String> documents = GlossaryMarkdownRenderer.renderAll(List.of(CONDITIONS, COMPARISON));

        assertThat(documents).containsOnlyKeys("README.md", "conditions.md", "comparison.md");
        assertThat(documents.get("conditions.md")).isEqualTo(GlossaryMarkdownRenderer.renderContext(CONDITIONS));
        assertThat(documents.get("README.md"))
                .isEqualTo(GlossaryMarkdownRenderer.renderIndex(List.of(CONDITIONS, COMPARISON)));
    }
}
