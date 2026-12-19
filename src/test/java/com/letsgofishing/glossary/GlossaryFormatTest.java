package com.letsgofishing.glossary;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.letsgofishing.glossary.Glossary.CodeLocation;
import com.letsgofishing.glossary.Glossary.GlossaryFile;
import com.letsgofishing.glossary.Glossary.Term;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 用語集の書式、ファイルの中の重複、英語名との対応を確かめる（要件 1.1、1.3、1.7、1.8、2.2、3.1、3.4）。
 *
 * <ul>
 *   <li>すべてのファイルがスキーマに合って読める（{@link GlossaryLoader#loadAll} が誤りを示す）
 *   <li>ファイルの中で、日本語と英語名（未定を除く）が重複しない。別のファイル（コンテキスト）とは比べない（1.3、1.8）
 *   <li>モジュールを持たないコンテキスト（comparison）では、全用語の英語名が未定でコード上の場所が空（1.7）。英語名が未定ならコード上の場所も空
 *   <li>英語名がある用語は、コード上の場所のどれか 1 つが英語名の単語の列を連続して含む（3.1）。英語名が未定の用語は除く（3.4）
 * </ul>
 *
 * <p>英語名との対応は場所の文字列だけで決まる。場所が実在するかは、{@code GlossaryCodeConsistencyTest}・{@code
 * GlossaryDatabaseConsistencyTest} が確かめる。
 */
class GlossaryFormatTest {

    @Test
    void 用語集の書式と重複と英語名との対応が正しい() {
        // 初版の用語集（タスク 5.x）を書くまでは YAML が無いので、検査を飛ばす。書いた後は必ず検査する
        assumeTrue(hasYaml(GlossaryLoader.GLOSSARY_DIR), "用語集の YAML がまだありません（初版はタスク 5.x で書く）");

        assertWellFormed(GlossaryLoader.GLOSSARY_DIR);
    }

    /** ディレクトリの用語集を読み、誤りが 1 つでもあれば、すべての誤りを示す {@link AssertionError} を投げる。 */
    static void assertWellFormed(Path dir) {
        List<GlossaryFile> files = GlossaryLoader.loadAll(dir);
        List<String> problems = files.isEmpty() ? List.of("用語集のファイルがありません（*.yaml）") : problems(files);
        if (!problems.isEmpty()) {
            throw new AssertionError(
                    "用語集（" + dir + "）に誤りが " + problems.size() + " 件あります:\n  - " + String.join("\n  - ", problems));
        }
    }

    /** 読み込んだ用語集の、重複・未定との不整合・英語名との対応の誤りを、ファイルの順・用語の順に並べる。 */
    static List<String> problems(List<GlossaryFile> files) {
        List<String> problems = new ArrayList<>();
        for (GlossaryFile file : files) {
            String fileName = file.context() + ".yaml";
            duplicates(file, Term::ja)
                    .forEach((ja, terms) ->
                            problems.add("%s: 日本語が重複しています: 「%s」（%d 件）".formatted(fileName, ja, terms.size())));
            duplicates(file, Term::en)
                    .forEach((en, terms) -> problems.add("%s: 英語名が重複しています: \"%s\"（用語: %s）"
                            .formatted(
                                    fileName,
                                    en,
                                    terms.stream().map(t -> "「" + t.ja() + "」").collect(joining("、")))));
            for (Term term : file.terms()) {
                problems.addAll(termProblems(fileName, file.module() == null, term));
            }
        }
        return problems;
    }

    private static List<String> termProblems(String fileName, boolean withoutModule, Term term) {
        String subject = "%s 用語「%s」".formatted(fileName, term.ja());
        String en = term.en();
        if (withoutModule && (en != null || !term.code().isEmpty())) {
            return List.of(subject + ": モジュールを持たないコンテキストでは、英語名を未定（null）にし、コード上の場所を空にしてください（英語名: " + en + "、場所: "
                    + notations(term) + "）");
        }
        if (en == null) {
            return term.code().isEmpty()
                    ? List.of()
                    : List.of(subject + ": 英語名が未定なのにコード上の場所があります（場所: " + notations(term) + "）");
        }
        List<String> needle = IdentifierTokens.split(en);
        boolean matched = term.code().stream()
                .anyMatch(location -> IdentifierTokens.containsSequence(matchName(location), needle));
        if (matched) {
            return List.of();
        }
        return List.of("%s の英語名 \"%s\": 英語名の単語の列（%s）を含むコード上の場所がありません（場所: %s）"
                .formatted(subject, en, String.join(" ", needle), notations(term)));
    }

    /**
     * 場所の文字列から、英語名と照らす名前を単語の列にして取り出す。{@code java} は型の単純名（入れ子の型は内側の型）と項目名、{@code config} はキー全体、
     * {@code db} はテーブル名と列名、{@code db-value}・{@code log}・{@code error} は値そのもの。
     */
    static List<String> matchName(CodeLocation location) {
        return switch (location) {
            case CodeLocation.JavaMember java ->
                concat(IdentifierTokens.split(simpleName(java.className())), java.member());
            case CodeLocation.ConfigKey config -> IdentifierTokens.split(config.key());
            case CodeLocation.DbObject db -> concat(IdentifierTokens.split(db.table()), db.column());
            case CodeLocation.DbValue dbValue -> IdentifierTokens.split(dbValue.value());
            case CodeLocation.LogSource log -> IdentifierTokens.split(log.name());
            case CodeLocation.ErrorCode error -> IdentifierTokens.split(error.code());
        };
    }

    private static String simpleName(String className) {
        return className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
    }

    private static List<String> concat(List<String> head, @Nullable String tail) {
        if (tail == null) {
            return head;
        }
        List<String> words = new ArrayList<>(head);
        words.addAll(IdentifierTokens.split(tail));
        return List.copyOf(words);
    }

    /** 値（null を除く）ごとに用語をまとめ、2 件以上あるものを、ファイルに最初に現れた順で返す。 */
    private static Map<String, List<Term>> duplicates(GlossaryFile file, Function<Term, @Nullable String> key) {
        Map<String, List<Term>> byKey = new LinkedHashMap<>();
        for (Term term : file.terms()) {
            String value = key.apply(term);
            if (value != null) {
                byKey.computeIfAbsent(value, k -> new ArrayList<>()).add(term);
            }
        }
        byKey.values().removeIf(terms -> terms.size() < 2);
        return byKey;
    }

    private static String notations(Term term) {
        return term.code().isEmpty()
                ? "なし"
                : term.code().stream().map(CodeLocation::notation).collect(joining("、"));
    }

    static boolean hasYaml(Path dir) {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.anyMatch(p -> p.getFileName().toString().endsWith(".yaml"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 検査そのものを、一時ディレクトリに置いたテスト用の用語集で確かめる。 */
    @Nested
    class 検査の判定 {

        private static final Path SCHEMA = Path.of("docs/glossary/schema.json");

        private static final String CONDITIONS_HEADER = """
                context: conditions
                title: 海の条件
                module: com.letsgofishing.conditions
                specs: [marine-conditions]
                scope:
                  packages: [com.letsgofishing.conditions]
                  configPrefixes: [letsgofishing.conditions]
                  tables: [forecast_cache]
                terms:
                """;

        private static final String COMPARISON_HEADER = """
                context: comparison
                title: 釣り場の比較
                module: null
                specs: [spot-comparison]
                scope:
                  packages: []
                  configPrefixes: []
                  tables: []
                terms:
                """;

        @TempDir
        Path dir;

        @Test
        void 正しい用語集なら成功する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term(
                                    "掲載なしの再確認を控える長さ",
                                    "tideNotPublishedTtl",
                                    "config:letsgofishing.conditions.tide-not-published-ttl")
                            + term("再取得を控える終わりの時刻", "retryNotBefore", "db:forecast_cache.retry_not_before")
                            + term(
                                    "観測地点の地点記号",
                                    "tideStationCode",
                                    "java:com.letsgofishing.conditions.domain.TideStation#code")
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("掲載なし", "NOT_PUBLISHED", "db-value:tide_table_cache.status=NOT_PUBLISHED")
                            + term("気象庁の潮位表", "jmaTideTable", "log:jma-tide-table")
                            + term("予報の期間の外", "outOfWindow", "error:conditions.out-of-window")
                            + term("予報のキャッシュ", "forecastCache", "db:forecast_cache"));
            // 同じ日本語が別のコンテキストで別の意味を持ってよい（1.8）
            write("comparison.yaml", COMPARISON_HEADER + undecided("運用者") + undecided("取得状態"));

            assertThatCode(() -> assertWellFormed(dir)).doesNotThrowAnyException();
        }

        @Test
        void 用語集のファイルが1つもなければ失敗する() throws IOException {
            Files.copy(SCHEMA, dir.resolve("schema.json"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("用語集のファイルがありません");
        }

        @Test
        void 読めないファイルがあれば失敗する() throws IOException {
            write("conditions.yaml", CONDITIONS_HEADER + "  - ja: 書きかけ\n");

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("書きかけ");
        }

        @Test
        void ファイルの中で日本語が重複すれば失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("取得状態", "FetchResult", "java:com.letsgofishing.conditions.FetchResult"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("日本語が重複")
                    .hasMessageContaining("取得状態");
        }

        @Test
        void ファイルの中で英語名が重複すれば失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("取得元の状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("英語名が重複")
                    .hasMessageContaining("SourceStatus")
                    .hasMessageContaining("取得状態")
                    .hasMessageContaining("取得元の状態");
        }

        @Test
        void 英語名が未定の用語どうしは重複としない() throws IOException {
            write("comparison.yaml", COMPARISON_HEADER + undecided("運用者") + undecided("比較の結果"));

            assertThatCode(() -> assertWellFormed(dir)).doesNotThrowAnyException();
        }

        @Test
        void モジュールを持たないコンテキストに英語名かコード上の場所があれば失敗する() throws IOException {
            write(
                    "comparison.yaml",
                    COMPARISON_HEADER
                            + undecided("運用者")
                            + term("比較の結果", "comparisonResult", "java:com.letsgofishing.comparison.ComparisonResult"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("comparison.yaml")
                    .hasMessageContaining("比較の結果")
                    .hasMessageContaining("モジュールを持たない")
                    .hasMessageNotContaining("運用者");
        }

        @Test
        void 英語名が未定なのにコード上の場所があれば失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER + term("取得状態", null, "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("取得状態")
                    .hasMessageContaining("英語名が未定");
        }

        @Test
        void 英語名を含む場所が1つもない用語があれば用語と英語名と場所を示して失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term(
                                    "再取得を控える終わりの時刻",
                                    "retryNotBefore",
                                    "db:forecast_cache.retry_after",
                                    "java:com.letsgofishing.conditions.ForecastCache#notBefore")
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("再取得を控える終わりの時刻")
                    .hasMessageContaining("retryNotBefore")
                    .hasMessageContaining("db:forecast_cache.retry_after")
                    .hasMessageContaining("java:com.letsgofishing.conditions.ForecastCache#notBefore")
                    .hasMessageNotContaining("取得状態");
        }

        @Test
        void 英語名があるのにコード上の場所が無い用語は失敗する() throws IOException {
            write("conditions.yaml", CONDITIONS_HEADER + term("取得状態", "SourceStatus"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("取得状態")
                    .hasMessageContaining("SourceStatus");
        }

        @Test
        void 英語名の単語の列は部分文字列では一致としない() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("失効した予報での代用", "stale", "java:com.letsgofishing.conditions.Forecast#staleness"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("失効した予報での代用");
        }

        @Test
        void 誤りを最初の1件で止めずにすべてのファイルについてまとめて示す() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("取得状態", "FetchResult", "java:com.letsgofishing.conditions.FetchResult")
                            + term("再取得を控える終わりの時刻", "retryNotBefore", "db:forecast_cache.retry_after"));
            write(
                    "comparison.yaml",
                    COMPARISON_HEADER
                            + term("比較の結果", "comparisonResult", "java:com.letsgofishing.comparison.ComparisonResult"));

            assertThatThrownBy(() -> assertWellFormed(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("日本語が重複")
                    .hasMessageContaining("再取得を控える終わりの時刻")
                    .hasMessageContaining("比較の結果");
        }

        private static String undecided(String ja) {
            return term(ja, null);
        }

        private static String term(String ja, String en, String... code) {
            StringBuilder codeYaml = new StringBuilder();
            if (code.length == 0) {
                codeYaml.append(" []\n");
            } else {
                codeYaml.append('\n');
                for (String location : code) {
                    codeYaml.append("      - \"").append(location).append("\"\n");
                }
            }
            return """
                      - ja: %s
                        en: %s
                        definition: %s の定義
                        kind: concept
                        exposure: internal
                        code:%s\
                        avoid: []
                        legacyNames: []
                    """.formatted(ja, en == null ? "null" : "\"" + en + "\"", ja, codeYaml);
        }

        private void write(String fileName, String yaml) throws IOException {
            Path schema = dir.resolve("schema.json");
            if (Files.notExists(schema)) {
                Files.copy(SCHEMA, schema);
            }
            Files.writeString(dir.resolve(fileName), yaml, StandardCharsets.UTF_8);
        }
    }

    /** 場所の文字列から英語名と照らす名前を取り出すしかた（design の「コード上の場所の書式」）。 */
    @Nested
    class 照合する名前 {

        @Test
        void javaは型の単純名と項目名をつなぐ() {
            assertThat(matchName(
                            new CodeLocation.JavaMember("com.letsgofishing.conditions.domain.TideStation", "code")))
                    .containsExactly("tide", "station", "code");
        }

        @Test
        void javaの入れ子の型は内側の型の単純名を使う() {
            assertThat(matchName(
                            new CodeLocation.JavaMember("com.letsgofishing.conditions.FetchResult$Failed", "problem")))
                    .containsExactly("failed", "problem");
        }

        @Test
        void javaの型だけなら型の単純名() {
            assertThat(matchName(new CodeLocation.JavaMember("com.letsgofishing.conditions.SourceStatus", null)))
                    .containsExactly("source", "status");
        }

        @Test
        void configはキー全体() {
            assertThat(matchName(new CodeLocation.ConfigKey("letsgofishing.conditions.tide-not-published-ttl")))
                    .containsExactly("letsgofishing", "conditions", "tide", "not", "published", "ttl");
        }

        @Test
        void dbはテーブル名と列名() {
            assertThat(matchName(new CodeLocation.DbObject("forecast_cache", "retry_not_before")))
                    .containsExactly("forecast", "cache", "retry", "not", "before");
            assertThat(matchName(new CodeLocation.DbObject("tide_station", null)))
                    .containsExactly("tide", "station");
        }

        @Test
        void db_valueとlogとerrorは値そのもの() {
            assertThat(matchName(new CodeLocation.DbValue("tide_table_cache", "status", "NOT_PUBLISHED")))
                    .containsExactly("not", "published");
            assertThat(matchName(new CodeLocation.LogSource("jma-tide-table"))).containsExactly("jma", "tide", "table");
            assertThat(matchName(new CodeLocation.ErrorCode("conditions.out-of-window")))
                    .containsExactly("conditions", "out", "of", "window");
        }
    }
}
