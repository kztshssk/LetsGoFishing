package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 用語集の読み込み（{@link GlossaryLoader}）を、小さな YAML の断片で確かめる（ubiquitous-language 要件 1.2、1.4、2.2）。
 *
 * <p>スキーマは正本（{@code docs/glossary/schema.json}）を一時ディレクトリに写して使う。断片はその隣に置く。
 */
class GlossaryLoaderTest {

    private static final Path SCHEMA = Path.of("docs/glossary/schema.json");

    /** ファイルの先頭の項目。用語の部分だけを差し替えて使う。 */
    private static final String HEADER = """
            context: conditions
            title: 海の条件
            module: com.letsgofishing.conditions
            specs: [marine-conditions]
            scope:
              packages: [com.letsgofishing.conditions]
              configPrefixes: [letsgofishing.conditions]
              tables: [forecast_cache]
            """;

    @TempDir
    Path dir;

    @Test
    void すべての項目をモデルに読める() throws IOException {
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 掲載なしの再確認を控える長さ
                    en: "tideNotPublishedTtl"
                    definition: 潮位表が掲載されていなかった地点・年を、もう一度問い合わせるまで待つ長さ
                    kind: duration
                    exposure: operational
                    code:
                      - "config:letsgofishing.conditions.tide-not-published-ttl"
                      - "java:com.letsgofishing.conditions.config.ConditionsProperties#tideNotPublishedTtl"
                      - "java:com.letsgofishing.conditions.SourceStatus"
                      - "db:forecast_cache.retry_not_before"
                      - "db:forecast_cache"
                      - "db-value:tide_table_cache.status=NOT_PUBLISHED"
                      - "log:jma-tide-table"
                      - "log-key:via"
                      - "error:conditions.out-of-window"
                    avoid:
                      - word: "not found"
                        note: 「無い」のではなく「掲載されていない」
                      - word: "jma-tide"
                        note: 古いソース名
                        scope: all
                        match: exact
                      - word: "station"
                        note: 古いログのキー
                        match: exact
                        target: log-key
                    legacyNames:
                      - name: lat_key
                        where: DB の列
                """);

        List<GlossaryFile> files = GlossaryLoader.loadAll(dir);

        assertThat(files).hasSize(1);
        GlossaryFile file = files.getFirst();
        assertThat(file.context()).isEqualTo("conditions");
        assertThat(file.title()).isEqualTo("海の条件");
        assertThat(file.module()).isEqualTo("com.letsgofishing.conditions");
        assertThat(file.specs()).containsExactly("marine-conditions");
        assertThat(file.scope())
                .isEqualTo(new Scope(
                        List.of("com.letsgofishing.conditions"),
                        List.of("letsgofishing.conditions"),
                        List.of("forecast_cache")));
        assertThat(file.terms()).hasSize(1);
        Term term = file.terms().getFirst();
        assertThat(term.ja()).isEqualTo("掲載なしの再確認を控える長さ");
        assertThat(term.en()).isEqualTo("tideNotPublishedTtl");
        assertThat(term.definition()).startsWith("潮位表が掲載されていなかった");
        assertThat(term.kind()).isEqualTo(TermKind.DURATION);
        assertThat(term.exposure()).isEqualTo(Exposure.OPERATIONAL);
        assertThat(term.code())
                .containsExactly(
                        new CodeLocation.ConfigKey("letsgofishing.conditions.tide-not-published-ttl"),
                        new CodeLocation.JavaMember(
                                "com.letsgofishing.conditions.config.ConditionsProperties", "tideNotPublishedTtl"),
                        new CodeLocation.JavaMember("com.letsgofishing.conditions.SourceStatus", null),
                        new CodeLocation.DbObject("forecast_cache", "retry_not_before"),
                        new CodeLocation.DbObject("forecast_cache", null),
                        new CodeLocation.DbValue("tide_table_cache", "status", "NOT_PUBLISHED"),
                        new CodeLocation.LogSource("jma-tide-table"),
                        new CodeLocation.LogKey("via"),
                        new CodeLocation.ErrorCode("conditions.out-of-window"));
        // 使わない語の scope・match・target は、書かなければコンテキストの範囲・単語の列・すべての種類の識別子での照合になる
        assertThat(term.avoid())
                .containsExactly(
                        new AvoidedWord(
                                "not found",
                                "「無い」のではなく「掲載されていない」",
                                AvoidScope.CONTEXT,
                                AvoidMatch.TOKENS,
                                AvoidTarget.ANY),
                        new AvoidedWord("jma-tide", "古いソース名", AvoidScope.ALL, AvoidMatch.EXACT, AvoidTarget.ANY),
                        new AvoidedWord(
                                "station", "古いログのキー", AvoidScope.CONTEXT, AvoidMatch.EXACT, AvoidTarget.LOG_KEY));
        assertThat(term.legacyNames()).containsExactly(new LegacyName("lat_key", "DB の列"));
    }

    @Test
    void 英語名とモジュールが未定のコンテキストを読める() throws IOException {
        write("comparison.yaml", """
                context: comparison
                title: 釣り場の比較
                module: null
                specs: [spot-comparison]
                scope:
                  packages: []
                  configPrefixes: []
                  tables: []
                terms:
                  - ja: 運用者
                    en: null
                    definition: 比較の画面を使って釣り場を選ぶ人
                    kind: concept
                    exposure: internal
                    code: []
                    avoid: []
                    legacyNames: []
                """);

        GlossaryFile file = GlossaryLoader.loadAll(dir).getFirst();

        assertThat(file.module()).isNull();
        assertThat(file.terms().getFirst().en()).isNull();
        assertThat(file.terms().getFirst().exposure()).isEqualTo(Exposure.INTERNAL);
        assertThat(file.terms().getFirst().kind()).isEqualTo(TermKind.CONCEPT);
    }

    @Test
    void 公開の範囲の3つの値を読める() throws IOException {
        write(
                "conditions.yaml",
                HEADER + "terms:\n" + term("内部の語", "internal") + term("運用の語", "operational")
                        + term("外部の語", "external-contract"));

        List<Term> terms = GlossaryLoader.loadAll(dir).getFirst().terms();

        assertThat(terms)
                .extracting(Term::exposure)
                .containsExactly(Exposure.INTERNAL, Exposure.OPERATIONAL, Exposure.EXTERNAL_CONTRACT);
    }

    @Test
    void NOと書いた値は真偽値ではなく文字列として読む() throws IOException {
        // YAML 1.1 では NO・ON・off が真偽値になる。YAML 1.2 として読むので文字列のまま
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: ノルウェー
                    en: NO
                    definition: ON
                    kind: concept
                    exposure: internal
                    code: ["log:off"]
                    avoid: []
                    legacyNames: []
                """);

        Term term = GlossaryLoader.loadAll(dir).getFirst().terms().getFirst();

        assertThat(term.en()).isEqualTo("NO");
        assertThat(term.definition()).isEqualTo("ON");
        assertThat(term.code()).containsExactly(new CodeLocation.LogSource("off"));
    }

    @Test
    void 必須の項目が欠けていればファイル名と用語の日本語と項目を示す() throws IOException {
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 掲載なしの再確認を控える長さ
                    en: "tideNotPublishedTtl"
                    kind: duration
                    exposure: operational
                    code: []
                    avoid: []
                    legacyNames: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("掲載なしの再確認を控える長さ")
                .hasMessageContaining("definition");
    }

    @Test
    void 公開の範囲が決められた値でなければファイル名と用語の日本語と項目と値を示す() throws IOException {
        write("conditions.yaml", HEADER + "terms:\n" + term("運用の語", "public"));

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("運用の語")
                .hasMessageContaining("exposure")
                .hasMessageContaining("public");
    }

    @Test
    void ファイルの先頭の項目が欠けていればファイル名と項目を示す() throws IOException {
        write("conditions.yaml", """
                context: conditions
                title: 海の条件
                module: com.letsgofishing.conditions
                specs: [marine-conditions]
                scope:
                  packages: []
                  configPrefixes: []
                terms: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("tables");
    }

    @Test
    void 書式に合わないコード上の場所を誤りにする() throws IOException {
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 取得元の状態
                    en: "status"
                    definition: 取得元から得た状態
                    kind: concept
                    exposure: operational
                    code: ["table:tide_table_cache", "db-value:tide_table_cache.status"]
                    avoid: []
                    legacyNames: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("取得元の状態")
                .hasMessageContaining("table:tide_table_cache")
                .hasMessageContaining("db-value:tide_table_cache.status");
    }

    @Test
    void ログのキーが英字で始まる語でなければ誤りにする() throws IOException {
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 潮位表の取得の経路
                    en: "via"
                    definition: 保存していたものか、取り直したものか
                    kind: concept
                    exposure: operational
                    code: ["log-key:1via", "log-key:via=", "log-key:"]
                    avoid: []
                    legacyNames: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("潮位表の取得の経路")
                .hasMessageContaining("log-key:1via")
                .hasMessageContaining("log-key:via=");
    }

    @Test
    void 使わない語の照合の対象が決められた値でなければ誤りにする() throws IOException {
        // 照合の対象に書けるのは log-key だけ（省けばすべての種類）
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 潮位観測地点コード
                    en: "tideStationCode"
                    definition: 地点記号
                    kind: concept
                    exposure: operational
                    code: []
                    avoid:
                      - word: "station"
                        note: 古いログのキー
                        target: java
                    legacyNames: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("潮位観測地点コード")
                .hasMessageContaining("avoid[0].target")
                .hasMessageContaining("java");
    }

    @Test
    void 重複したキーを誤りにしてファイル名と行を示す() throws IOException {
        write("conditions.yaml", HEADER + """
                terms:
                  - ja: 掲載なしの再確認を控える長さ
                    en: "tideNotPublishedTtl"
                    definition: 潮位表が掲載されていなかった地点・年を、もう一度問い合わせるまで待つ長さ
                    definition: 二度目の定義
                    kind: duration
                    exposure: operational
                    code: []
                    avoid: []
                    legacyNames: []
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("definition")
                // HEADER の 8 行 + terms: + 4 行目
                .hasMessageContaining("13 行");
    }

    @Test
    void コンテキストがファイル名と違えば誤りにする() throws IOException {
        write("spots.yaml", HEADER + "terms: []\n");

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("spots.yaml")
                .hasMessageContaining("conditions");
    }

    @Test
    void 複数のファイルと用語の誤りを最初の1件で止めずにまとめて示す() throws IOException {
        write("conditions.yaml", HEADER + "terms:\n" + term("一つ目の語", "public") + term("二つ目の語", "secret"));
        write("spots.yaml", """
                context: spots
                title: 釣り場
                module: com.letsgofishing.spots
                specs: [spot-registry]
                scope: {packages: [], configPrefixes: [], tables: []}
                terms:
                  - ja: 釣り場
                    en: spot
                    en: spot2
                """);

        assertThatThrownBy(() -> GlossaryLoader.loadAll(dir))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("一つ目の語")
                .hasMessageContaining("二つ目の語")
                .hasMessageContaining("spots.yaml");
    }

    private static String term(String ja, String exposure) {
        return """
                  - ja: %s
                    en: null
                    definition: %s の定義
                    kind: concept
                    exposure: %s
                    code: []
                    avoid: []
                    legacyNames: []
                """.formatted(ja, ja, exposure);
    }

    private void write(String fileName, String yaml) throws IOException {
        Path schema = dir.resolve("schema.json");
        if (Files.notExists(schema)) {
            Files.copy(SCHEMA, schema);
        }
        Files.writeString(dir.resolve(fileName), yaml, StandardCharsets.UTF_8);
    }
}
