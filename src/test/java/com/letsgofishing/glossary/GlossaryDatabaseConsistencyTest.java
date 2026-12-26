package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.TestcontainersConfiguration;
import com.letsgofishing.glossary.Glossary.AvoidMatch;
import com.letsgofishing.glossary.Glossary.AvoidScope;
import com.letsgofishing.glossary.Glossary.AvoidTarget;
import com.letsgofishing.glossary.Glossary.AvoidedWord;
import com.letsgofishing.glossary.Glossary.CodeLocation;
import com.letsgofishing.glossary.Glossary.GlossaryFile;
import com.letsgofishing.glossary.Glossary.Term;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 用語集と DB の照合と、DB の識別子の形式の検査（ubiquitous-language 要件 3.1〜3.4）。Flyway で全マイグレーションを適用した PostgreSQL 17 のカタログを読む。
 *
 * <ul>
 *   <li>DB の場所（{@code db:テーブル[.列]}、{@code db-value:テーブル.列=値}）が実在する（ubiquitous-language 要件 3.1）。{@code db-value} は、その列の CHECK 制約の定義に値が文字列として現れること
 *   <li>使わない語が、ファイルの {@code scope} の {@code tables}（{@code scope: all} なら全テーブル）のテーブル名・列名に現れない（ubiquitous-language 要件 3.2）。照合のしかたは
 *       {@link GlossaryCodeConsistencyTest} と同じ（{@code match: tokens} は単語の列、{@code match: exact} は名前全体との一致）。{@code target: log-key} の語は DB の名前と照合しない
 *   <li>テーブル名・列名・制約名が、すべて英小文字で始まり英小文字・数字・アンダースコアだけからなる（ubiquitous-language 要件 3.3）。用語集によらず検査する
 *   <li>英語名が未定の用語は照合から除く（ubiquitous-language 要件 3.4）
 * </ul>
 *
 * <p>適用済みのマイグレーションの古い名前（V2 の {@code lat_key} など）は、今のカタログに残っていなければ現れないので誤検出しない。
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class GlossaryDatabaseConsistencyTest {

    private static final Path SCHEMA = Path.of("docs/glossary/schema.json");

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @TempDir
    Path dir;

    @Test
    void 用語集とDBが食い違わない() {
        assertConsistent(GlossaryLoader.GLOSSARY_DIR, Catalog.read(jdbcTemplate));
    }

    @Test
    void DBのテーブル名と列名と制約名はすべて英小文字で始まり英小文字と数字とアンダースコアだけからなる() {
        Catalog catalog = Catalog.read(jdbcTemplate);

        // カタログを読めていること（Flyway の履歴の表も対象に含む）を確かめてから、形式を検査する
        assertThat(catalog.columnsByTable())
                .containsKeys("spot", "forecast_cache", "tide_table_cache", "tide_station", "flyway_schema_history");
        assertThat(catalog.constraints())
                .extracting(Constraint::name)
                .contains("spot_pkey", "tide_table_cache_status_check");
        assertThatCode(() -> assertIdentifiersWellFormed(catalog)).doesNotThrowAnyException();
    }

    // ---- 検査の判定（テスト用の用語集と、今のスキーマ） ----

    private static final String CONDITIONS_HEADER = """
            context: conditions
            title: 海の条件
            module: com.letsgofishing.conditions
            specs: [marine-conditions]
            scope:
              packages: [com.letsgofishing.conditions]
              configPrefixes: [letsgofishing.conditions]
              tables: [forecast_cache, tide_table_cache, tide_station]
            terms:
            """;

    private static final String SPOTS_HEADER = """
            context: spots
            title: 釣り場
            module: com.letsgofishing.spots
            specs: [fishing-spot-map]
            scope:
              packages: [com.letsgofishing.spots]
              configPrefixes: [letsgofishing.spots]
              tables: [spot]
            terms:
            """;

    @Test
    void 実在するDBの場所だけなら成功する() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + term("予報のキャッシュ", "forecastCache", "db:forecast_cache")
                        + term("再取得を控える期限", "retryNotBefore", "db:forecast_cache.retry_not_before")
                        + term("掲載なし", "NOT_PUBLISHED", "db-value:tide_table_cache.status=NOT_PUBLISHED")
                        + term("波の予報", "MARINE", "db-value:forecast_cache.kind=MARINE"));
        write("spots.yaml", SPOTS_HEADER + term("サーフ", "SURF", "db-value:spot.spot_type=SURF"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 実在しないDBの場所があれば用語と英語名と場所を示して失敗する() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + term("予報のキャッシュ", "forecastCache", "db:forecast_cache")
                        + term("存在しない表", "noSuchTable", "db:no_such_table")
                        + term("存在しない列", "noSuchColumn", "db:forecast_cache.no_such_column")
                        + term("存在しない値", "UNKNOWN", "db-value:tide_table_cache.status=UNKNOWN")
                        + term("値の一部", "PUBLISHED", "db-value:tide_table_cache.status=PUBLISHED")
                        + term("CHECK のない列", "year", "db-value:tide_table_cache.year=2026")
                        + term("存在しない表の値", "noSuchValue", "db-value:no_such_table.status=FOUND"));

        assertThatThrownBy(() -> assertConsistent(dir, Catalog.read(jdbcTemplate)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("存在しない表")
                .hasMessageContaining("noSuchTable")
                .hasMessageContaining("db:no_such_table")
                .hasMessageContaining("db:forecast_cache.no_such_column")
                .hasMessageContaining("db-value:tide_table_cache.status=UNKNOWN")
                .hasMessageContaining("db-value:tide_table_cache.status=PUBLISHED")
                .hasMessageContaining("db-value:tide_table_cache.year=2026")
                .hasMessageContaining("db-value:no_such_table.status=FOUND")
                .hasMessageNotContaining("予報のキャッシュ");
    }

    @Test
    void 英語名が未定の用語は照合から除く() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER + termAvoiding("未定の用語", null, avoid("lat key", null), "db:no_such_table"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 範囲のテーブルの名前と列名に使わない語が現れれば語と場所を示して失敗する() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + termAvoiding("緯度のキー", "latitudeKey", avoid("latitude key", null), "db:forecast_cache")
                        + termAvoiding("潮位表", "tideTable", avoid("table cache", null), "db:tide_table_cache"));

        assertThatThrownBy(() -> assertConsistent(dir, Catalog.read(jdbcTemplate)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conditions.yaml")
                .hasMessageContaining("緯度のキー")
                .hasMessageContaining("latitude key")
                .hasMessageContaining("「forecast_cache.latitude_key」")
                .hasMessageContaining("table cache")
                .hasMessageContaining("「tide_table_cache」");
    }

    @Test
    void 単語の途中の部分文字列では当たらない() throws IOException {
        // stat は status の部分文字列だが単語ではない。lat は latitude の部分文字列だが単語ではない
        write(
                "spots.yaml",
                SPOTS_HEADER + termAvoiding("状態", "state", avoid("stat", null) + avoid("lat", null), "db:spot"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 範囲の外のテーブルにだけ現れる使わない語では失敗しない() throws IOException {
        write("spots.yaml", SPOTS_HEADER + termAvoiding("釣り場", "spot", avoid("latitude key", null), "db:spot"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 使わない語の範囲が全体なら全テーブルで照合する() throws IOException {
        write("spots.yaml", SPOTS_HEADER + termAvoiding("釣り場", "spot", avoid("latitude key", "scope: all"), "db:spot"));

        assertThatThrownBy(() -> assertConsistent(dir, Catalog.read(jdbcTemplate)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("spots.yaml")
                .hasMessageContaining("latitude key")
                .hasMessageContaining("「forecast_cache.latitude_key」");
    }

    @Test
    void 完全一致の語は名前全体と一致したときだけ当たる() throws IOException {
        // 単語の列なら当たる語（tide_table は tide_table_cache に含まれる）も、完全一致では当たらない
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + termAvoiding(
                                "潮位表",
                                "tideTable",
                                avoid("tide_table", "match: exact") + avoid("lat", "match: exact"),
                                "db:tide_table_cache"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 完全一致の語が表名か列名の全体と一致すれば失敗する() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + termAvoiding(
                                "潮位表",
                                "tideTable",
                                avoid("tide_table_cache", "match: exact") + avoid("latitude_key", "match: exact"),
                                "db:tide_table_cache"));

        assertThatThrownBy(() -> assertConsistent(dir, Catalog.read(jdbcTemplate)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("完全一致")
                .hasMessageContaining("「tide_table_cache」")
                .hasMessageContaining("「forecast_cache.latitude_key」");
    }

    @Test
    void 照合の対象をログのキーに絞った語はDBの表名と列名には当たらない() throws IOException {
        // 絞らなければ tide_table_cache.station_code に当たる
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + termAvoiding(
                                "潮位観測地点コード",
                                "tideStationCode",
                                avoid("station_code", "match: exact\n        target: log-key")
                                        + avoid("station code", "target: log-key"),
                                "db:tide_table_cache.station_code"));

        assertThatCode(() -> assertConsistent(dir, Catalog.read(jdbcTemplate))).doesNotThrowAnyException();
    }

    @Test
    void 誤りを最初の1件で止めずにすべてのファイルについてまとめて示す() throws IOException {
        write(
                "conditions.yaml",
                CONDITIONS_HEADER
                        + term("存在しない表", "noSuchTable", "db:no_such_table")
                        + termAvoiding("緯度のキー", "latitudeKey", avoid("latitude key", null), "db:forecast_cache"));
        write("spots.yaml", SPOTS_HEADER + term("存在しない値", "PIER", "db-value:spot.spot_type=PIER"));

        assertThatThrownBy(() -> assertConsistent(dir, Catalog.read(jdbcTemplate)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("db:no_such_table")
                .hasMessageContaining("latitude key")
                .hasMessageContaining("spots.yaml")
                .hasMessageContaining("db-value:spot.spot_type=PIER");
    }

    @Test
    void 形式に合わないテーブル名と列名と制約名があれば識別子と種類をすべて示して失敗する() {
        // DDL は PostgreSQL ではトランザクションの中で行えるので、作った表はロールバックで消える（他のテストのスキーマを変えない）
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Catalog catalog = transaction.execute(status -> {
            status.setRollbackOnly();
            jdbcTemplate.execute("""
                    CREATE TABLE "BadTable" (
                        "Bad-Column" integer,
                        "1st_column" integer,
                        good_column  integer,
                        CONSTRAINT "BadTable_check" CHECK ("1st_column" > 0)
                    )
                    """);
            return Catalog.read(jdbcTemplate);
        });

        assertThatThrownBy(() -> assertIdentifiersWellFormed(catalog))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("テーブル「BadTable」")
                .hasMessageContaining("列「BadTable.Bad-Column」")
                .hasMessageContaining("列「BadTable.1st_column」")
                .hasMessageContaining("制約「BadTable_check」")
                .hasMessageNotContaining("good_column")
                .hasMessageNotContaining("「spot」");
        assertThat(Catalog.read(jdbcTemplate).columnsByTable()).doesNotContainKey("BadTable");
    }

    /** 使わない語の YAML（{@code avoid:} の要素 1 つ）。{@code option} は {@code scope: all} などの追加の項目。 */
    private static String avoid(String word, String option) {
        return "\n      - word: \"" + word + "\"\n        note: 理由" + (option == null ? "" : "\n        " + option);
    }

    private static String term(String ja, String en, String... code) {
        return termAvoiding(ja, en, null, code);
    }

    private static String termAvoiding(String ja, String en, String avoid, String... code) {
        StringBuilder codeYaml = new StringBuilder();
        if (code.length == 0) {
            codeYaml.append(" []");
        } else {
            for (String location : code) {
                codeYaml.append("\n      - \"").append(location).append('"');
            }
        }
        return """
                  - ja: %s
                    en: %s
                    definition: %s の定義
                    kind: concept
                    exposure: internal
                    code:%s
                    avoid:%s
                    legacyNames: []
                """.formatted(ja, en == null ? "null" : "\"" + en + "\"", ja, codeYaml, avoid == null ? " []" : avoid);
    }

    private void write(String fileName, String yaml) throws IOException {
        Path schema = dir.resolve("schema.json");
        if (Files.notExists(schema)) {
            Files.copy(SCHEMA, schema);
        }
        Files.writeString(dir.resolve(fileName), yaml, StandardCharsets.UTF_8);
    }

    // ---- 検査の本体 ----

    /** ディレクトリの用語集を DB のカタログと照らし、誤りが 1 つでもあれば、すべての誤りを示す {@link AssertionError} を投げる。 */
    static void assertConsistent(Path dir, Catalog catalog) {
        List<String> problems = problems(GlossaryLoader.loadAll(dir), catalog);
        if (!problems.isEmpty()) {
            throw new AssertionError("用語集（" + dir + "）と DB の食い違いが " + problems.size() + " 件あります:\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    /** DB の識別子の形式（ubiquitous-language 要件 3.3）を検査し、合わないものが 1 つでもあれば、すべてを示す {@link AssertionError} を投げる。 */
    static void assertIdentifiersWellFormed(Catalog catalog) {
        List<String> problems = identifierProblems(catalog);
        if (!problems.isEmpty()) {
            throw new AssertionError("DB の識別子が形式 " + WELL_FORMED + " に合いません（" + problems.size() + " 件）:\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    private static final Pattern WELL_FORMED = Pattern.compile("^[a-z][a-z0-9_]*$");

    /** DB の場所の実在（ubiquitous-language 要件 3.1）と使わない語（ubiquitous-language 要件 3.2）の誤りを、ファイルの順・用語の順に並べる。英語名が未定の用語は除く（ubiquitous-language 要件 3.4）。 */
    static List<String> problems(List<GlossaryFile> files, Catalog catalog) {
        List<DbName> names = catalog.names();
        List<String> problems = new ArrayList<>();
        for (GlossaryFile file : files) {
            String fileName = file.context() + ".yaml";
            for (Term term : file.terms()) {
                if (term.en() == null) {
                    continue;
                }
                String subject = "%s 用語「%s」（英語名 \"%s\"）".formatted(fileName, term.ja(), term.en());
                for (CodeLocation location : term.code()) {
                    if (!catalog.contains(location)) {
                        problems.add(subject + ": DB の場所が見つかりません: " + location.notation());
                    }
                }
                for (AvoidedWord avoided : term.avoid()) {
                    for (DbName name : names) {
                        boolean inScope = avoided.scope() == AvoidScope.ALL
                                || file.scope().tables().contains(name.table());
                        if (inScope && name.matches(avoided)) {
                            problems.add("%s: 使わない語 \"%s\"（%s）が%s「%s」に現れています"
                                    .formatted(
                                            subject,
                                            avoided.word(),
                                            avoided.match() == AvoidMatch.EXACT ? "完全一致" : "単語の列",
                                            name.kind().label,
                                            name.qualified()));
                        }
                    }
                }
            }
        }
        return problems;
    }

    /** 形式に合わないテーブル名・列名・制約名を、種類と名前で示す（ubiquitous-language 要件 3.3）。 */
    static List<String> identifierProblems(Catalog catalog) {
        List<String> problems = new ArrayList<>();
        for (DbName name : catalog.names()) {
            if (!WELL_FORMED.matcher(name.name()).matches()) {
                problems.add(name.kind().label + "「" + name.qualified() + "」");
            }
        }
        for (Constraint constraint : catalog.constraints()) {
            if (!WELL_FORMED.matcher(constraint.name()).matches()) {
                problems.add("制約「" + constraint.name() + "」（テーブル " + constraint.table() + "）");
            }
        }
        return problems;
    }

    /** 照合の材料にする DB の名前の種類。 */
    enum DbNameKind {
        TABLE("テーブル"),
        COLUMN("列");

        private final String label;

        DbNameKind(String label) {
            this.label = label;
        }
    }

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^A-Za-z0-9]+");

    /**
     * テーブル名か列名。{@code name} は名前そのもの、{@code table} は使わない語の範囲を決めるテーブル名。
     *
     * <p>単語の列の作り方は {@link GlossaryCodeConsistencyTest.Identifier} と同じ（英字と数字以外を区切りとみなしてから {@link
     * IdentifierTokens#split} で分ける）。
     */
    record DbName(DbNameKind kind, String table, String name) {

        String qualified() {
            return kind == DbNameKind.TABLE ? table : table + "." + name;
        }

        boolean matches(AvoidedWord avoided) {
            if (avoided.target() != AvoidTarget.ANY) {
                // 種類を絞った語（ログのキーだけなど）は DB の名前と照合しない
                return false;
            }
            if (avoided.match() == AvoidMatch.EXACT) {
                return name.equals(avoided.word());
            }
            List<String> needle = words(avoided.word());
            // 英字・数字を含まない使わない語（日本語の語など）は、DB の名前に単語の列として現れない
            return !needle.isEmpty() && IdentifierTokens.containsSequence(words(name), needle);
        }

        private static List<String> words(String text) {
            return IdentifierTokens.split(NON_ALPHANUMERIC.matcher(text).replaceAll(" "));
        }
    }

    /**
     * 制約。{@code type} は {@code pg_constraint.contype}（{@code c} は CHECK）、{@code columns} は制約が参照する列、{@code definition} は
     * {@code pg_get_constraintdef} の結果。
     */
    record Constraint(String table, String name, String type, List<String> columns, String definition) {

        private static final Pattern STRING_LITERAL = Pattern.compile("'((?:[^']|'')*)'");

        boolean isCheckOn(String table, String column) {
            return type.equals("c") && this.table.equals(table) && columns.contains(column);
        }

        /** 定義の中の文字列リテラルの値。{@code IN ('FOUND', ...)} は {@code ARRAY['FOUND'::character varying, ...]} の形で現れる。 */
        Set<String> stringValues() {
            Set<String> values = new LinkedHashSet<>();
            Matcher matcher = STRING_LITERAL.matcher(definition);
            while (matcher.find()) {
                values.add(matcher.group(1).replace("''", "'"));
            }
            return values;
        }
    }

    /**
     * 今のスキーマ（{@code current_schema()}）のカタログ。Flyway の履歴の表を含む。テーブルは名前の順、列は定義の順。
     *
     * <p>テーブルと列は {@code information_schema}、制約は {@code pg_constraint} から読む。PostgreSQL 17 の {@code
     * information_schema.table_constraints} は NOT NULL を {@code 2200_16385_1_not_null} のような自動の名前で示すが、これはマイグレーションで
     * 名付けた制約ではないので、NOT NULL を含まない {@code pg_constraint} を使う。
     */
    record Catalog(Map<String, List<String>> columnsByTable, List<Constraint> constraints) {

        static Catalog read(JdbcTemplate jdbc) {
            Map<String, List<String>> columnsByTable = new LinkedHashMap<>();
            jdbc.query("""
                    SELECT t.table_name, c.column_name
                    FROM information_schema.tables t
                    LEFT JOIN information_schema.columns c
                      ON c.table_schema = t.table_schema AND c.table_name = t.table_name
                    WHERE t.table_schema = current_schema() AND t.table_type = 'BASE TABLE'
                    ORDER BY t.table_name, c.ordinal_position
                    """, rs -> {
                List<String> columns = columnsByTable.computeIfAbsent(rs.getString(1), table -> new ArrayList<>());
                String column = rs.getString(2);
                if (column != null) {
                    columns.add(column);
                }
            });
            List<Constraint> constraints = jdbc.query(
                    """
                    SELECT cl.relname::text AS table_name, co.conname::text AS name, co.contype::text AS type,
                           pg_get_constraintdef(co.oid) AS definition,
                           ARRAY(SELECT a.attname::text
                                 FROM unnest(co.conkey) WITH ORDINALITY AS k(attnum, position)
                                 JOIN pg_attribute a ON a.attrelid = co.conrelid AND a.attnum = k.attnum
                                 ORDER BY k.position) AS columns
                    FROM pg_constraint co
                    JOIN pg_class cl ON cl.oid = co.conrelid
                    JOIN pg_namespace n ON n.oid = cl.relnamespace
                    WHERE n.nspname = current_schema()
                    ORDER BY cl.relname, co.conname
                    """,
                    (rs, rowNum) -> new Constraint(
                            rs.getString("table_name"),
                            rs.getString("name"),
                            rs.getString("type"),
                            List.of((String[]) rs.getArray("columns").getArray()),
                            rs.getString("definition")));
            Map<String, List<String>> copied = new LinkedHashMap<>();
            columnsByTable.forEach((table, columns) -> copied.put(table, List.copyOf(columns)));
            return new Catalog(Collections.unmodifiableMap(copied), List.copyOf(constraints));
        }

        /** テーブル名と列名（テーブルごとに、テーブル名、続けてその列名）。 */
        List<DbName> names() {
            List<DbName> names = new ArrayList<>();
            columnsByTable.forEach((table, columns) -> {
                names.add(new DbName(DbNameKind.TABLE, table, table));
                columns.forEach(column -> names.add(new DbName(DbNameKind.COLUMN, table, column)));
            });
            return names;
        }

        /** DB の場所が実在するか。DB 以外の場所は {@link GlossaryCodeConsistencyTest} が確かめるので、ここでは問わない。 */
        boolean contains(CodeLocation location) {
            return switch (location) {
                case CodeLocation.DbObject db -> {
                    List<String> columns = columnsByTable.get(db.table());
                    yield columns != null && (db.column() == null || columns.contains(db.column()));
                }
                case CodeLocation.DbValue dbValue ->
                    constraints.stream()
                            .filter(c -> c.isCheckOn(dbValue.table(), dbValue.column()))
                            .anyMatch(c -> c.stringValues().contains(dbValue.value()));
                case CodeLocation.JavaMember java -> true;
                case CodeLocation.ConfigKey config -> true;
                case CodeLocation.LogSource log -> true;
                case CodeLocation.LogKey logKey -> true;
                case CodeLocation.ErrorCode error -> true;
            };
        }
    }
}
