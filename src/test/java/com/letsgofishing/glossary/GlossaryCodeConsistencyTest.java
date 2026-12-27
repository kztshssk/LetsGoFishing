package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.glossary.Glossary.AvoidMatch;
import com.letsgofishing.glossary.Glossary.AvoidScope;
import com.letsgofishing.glossary.Glossary.AvoidTarget;
import com.letsgofishing.glossary.Glossary.AvoidedWord;
import com.letsgofishing.glossary.Glossary.CodeLocation;
import com.letsgofishing.glossary.Glossary.GlossaryFile;
import com.letsgofishing.glossary.Glossary.Scope;
import com.letsgofishing.glossary.Glossary.Term;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MappingIterator;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * 用語集と、Java・設定キー・ログ・エラーコードとの照合（ubiquitous-language 要件 3.1、3.2、3.4）。DB は {@code GlossaryDatabaseConsistencyTest} が扱う。Spring は起動しない。
 *
 * <ul>
 *   <li>コード上の場所（{@code java}・{@code config}・{@code log}・{@code log-key}・{@code error}）が本番のコードに実在する（ubiquitous-language 要件 3.1）。英語名との対応は
 *       {@link GlossaryFormatTest} が判定する
 *   <li>使わない語が、ファイルの {@code scope}（{@code packages}・{@code configPrefixes}。{@code scope: all} なら全体）の識別子に現れない（ubiquitous-language 要件 3.2）。
 *       {@code match: tokens} は単語の列が連続して含まれれば当たり、{@code match: exact} は識別子全体（文字列リテラルの中のログのキーを含む）と一致したときだけ当たる。
 *       {@code target: log-key} の語はログのキーとだけ照合する
 *   <li>英語名が未定の用語は照合から除く（ubiquitous-language 要件 3.4）
 * </ul>
 */
class GlossaryCodeConsistencyTest {

    @Test
    void 用語集とコードが食い違わない() {
        assertConsistent(GlossaryLoader.GLOSSARY_DIR);
    }

    /** ディレクトリの用語集をコードと照らし、誤りが 1 つでもあれば、すべての誤りを示す {@link AssertionError} を投げる。 */
    static void assertConsistent(Path dir) {
        List<String> problems = problems(GlossaryLoader.loadAll(dir), Codebase.production());
        if (!problems.isEmpty()) {
            throw new AssertionError("用語集（" + dir + "）とコードの食い違いが " + problems.size() + " 件あります:\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    /** コード上の場所の実在（ubiquitous-language 要件 3.1）と使わない語（ubiquitous-language 要件 3.2）の誤りを、ファイルの順・用語の順に並べる。英語名が未定の用語は除く（ubiquitous-language 要件 3.4）。 */
    static List<String> problems(List<GlossaryFile> files, Codebase codebase) {
        List<String> problems = new ArrayList<>();
        for (GlossaryFile file : files) {
            String fileName = file.context() + ".yaml";
            for (Term term : file.terms()) {
                if (term.en() == null) {
                    continue;
                }
                String subject = "%s 用語「%s」（英語名 \"%s\"）".formatted(fileName, term.ja(), term.en());
                for (CodeLocation location : term.code()) {
                    if (!codebase.contains(location)) {
                        problems.add(subject + ": コード上の場所が見つかりません: " + location.notation());
                    }
                }
                for (AvoidedWord avoided : term.avoid()) {
                    for (Identifier identifier : codebase.identifiers()) {
                        if (identifier.inScope(avoided.scope(), file.scope()) && identifier.matches(avoided)) {
                            problems.add("%s: 使わない語 \"%s\"（%s）が%s「%s」に現れています（%s）"
                                    .formatted(
                                            subject,
                                            avoided.word(),
                                            avoided.match() == AvoidMatch.EXACT ? "完全一致" : "単語の列",
                                            identifier.kind().label,
                                            identifier.name(),
                                            identifier.place()));
                        }
                    }
                }
            }
        }
        return problems;
    }

    /** 照合の材料にする識別子の種類。{@code CONFIG} は設定キーの接頭辞で、それ以外はパッケージで範囲を決める。 */
    enum IdentifierKind {
        CLASS("クラス"),
        MEMBER("項目・メソッド・列挙値"),
        CONFIG("設定キー"),
        LITERAL("文字列リテラル"),
        /** 文字列リテラルの中の {@code キー=} のキー。完全一致の照合のためにある（単語の列は {@link #LITERAL} で照合済み）。 */
        LOG_KEY("ログのキー");

        private final String label;

        IdentifierKind(String label) {
            this.label = label;
        }
    }

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^A-Za-z0-9]+");

    /**
     * 使わない語と照らす識別子。{@code owner} は範囲を決める名前で、{@code CONFIG} なら設定キー、それ以外ならパッケージ名。{@code place} は誤りに示す場所。
     *
     * <p>単語の列は、英字と数字以外を区切りとみなしてから {@link IdentifierTokens#split} で分ける（文字列リテラルの中の英字の語を取り出すため）。
     */
    record Identifier(IdentifierKind kind, String name, String owner, String place, List<String> tokens) {

        Identifier(IdentifierKind kind, String name, String owner, String place) {
            this(kind, name, owner, place, words(name));
        }

        boolean inScope(AvoidScope avoidScope, Scope scope) {
            if (avoidScope == AvoidScope.ALL) {
                return true;
            }
            List<String> prefixes = kind == IdentifierKind.CONFIG ? scope.configPrefixes() : scope.packages();
            return prefixes.stream().anyMatch(prefix -> owner.equals(prefix) || owner.startsWith(prefix + "."));
        }

        boolean matches(AvoidedWord avoided) {
            if (avoided.target() == AvoidTarget.LOG_KEY && kind != IdentifierKind.LOG_KEY) {
                return false;
            }
            if (avoided.match() == AvoidMatch.EXACT) {
                return name.equals(avoided.word());
            }
            if (kind == IdentifierKind.LOG_KEY && avoided.target() == AvoidTarget.ANY) {
                // 対象を絞らなければ、ログのキーの単語は、それを含む文字列リテラルの単語の列として照合済み（同じ誤りを 2 度示さない）
                return false;
            }
            List<String> needle = words(avoided.word());
            // 英字・数字を含まない使わない語（日本語の語など）は、識別子に単語の列として現れない
            return !needle.isEmpty() && IdentifierTokens.containsSequence(tokens, needle);
        }

        private static List<String> words(String text) {
            return IdentifierTokens.split(NON_ALPHANUMERIC.matcher(text).replaceAll(" "));
        }
    }

    /**
     * 本番のコードから集めた照合の材料（DB を除く）。
     *
     * <ul>
     *   <li>クラスと、宣言された項目・record の要素・メソッド・列挙値（ArchUnit で本番のクラスを読む。合成されたものは除く）
     *   <li>{@code src/main/resources/application*.yml} を平らにした設定キー
     *   <li>{@code src/main/java} の文字列リテラル（コメントは読まない）。ログのソース名とエラーコードの照合に使う
     *   <li>文字列リテラルの中のログのキー（{@link StringLiteral#logKeys}）
     * </ul>
     *
     * <p>テストのコードは読まない。引数名とローカル変数名はクラスファイルから読めないので、照合の対象にならない。
     */
    record Codebase(
            Map<String, Set<String>> membersByClass,
            Set<String> configKeys,
            Set<String> literals,
            Set<String> logKeys,
            List<Identifier> identifiers) {

        private static final Path MAIN_JAVA = Path.of("src/main/java");

        private static final Path MAIN_RESOURCES = Path.of("src/main/resources");

        private static final String ROOT_PACKAGE = "com.letsgofishing";

        private static final YAMLMapper YAML = YAMLMapper.builder().build();

        /** 本番のコードは実行中に変わらないので、1 度だけ集める。 */
        static Codebase production() {
            return Production.INSTANCE;
        }

        private static final class Production {
            private static final Codebase INSTANCE = collect();
        }

        boolean contains(CodeLocation location) {
            return switch (location) {
                case CodeLocation.JavaMember java -> {
                    Set<String> members = membersByClass.get(java.className());
                    yield members != null && (java.member() == null || members.contains(java.member()));
                }
                case CodeLocation.ConfigKey config -> configKeys.contains(config.key());
                case CodeLocation.LogSource log -> literals.contains(log.name());
                case CodeLocation.LogKey logKey -> logKeys.contains(logKey.key());
                case CodeLocation.ErrorCode error -> literals.contains(error.code());
                // DB の場所は GlossaryDatabaseConsistencyTest が確かめる
                case CodeLocation.DbObject db -> true;
                case CodeLocation.DbValue dbValue -> true;
            };
        }

        private static Codebase collect() {
            Map<String, Set<String>> membersByClass = new HashMap<>();
            Set<String> configKeys = new HashSet<>();
            List<Identifier> identifiers = new ArrayList<>();
            collectClasses(membersByClass, identifiers);
            for (Path file : files(MAIN_RESOURCES, 1, name -> name.matches("application.*\\.ya?ml"))) {
                String place = toSlashes(file);
                for (String key : flattenYaml(file)) {
                    configKeys.add(key);
                    identifiers.add(new Identifier(IdentifierKind.CONFIG, key, key, place));
                }
            }
            Map<String, String> sources = new HashMap<>();
            for (Path file : files(MAIN_JAVA, Integer.MAX_VALUE, name -> name.endsWith(".java"))) {
                sources.put(toSlashes(MAIN_JAVA.relativize(file)), readString(file));
            }
            Codebase literals = fromSources(sources);
            identifiers.addAll(literals.identifiers());
            return new Codebase(
                    Map.copyOf(membersByClass),
                    Set.copyOf(configKeys),
                    literals.literals(),
                    literals.logKeys(),
                    List.copyOf(identifiers));
        }

        /**
         * Java のソースの文字列リテラルとログのキーだけを材料にする（クラスと設定キーは持たない）。キーは {@code src/main/java} からの相対パス（{@code /}
         * 区切り）で、パッケージはそのディレクトリから決める。
         */
        static Codebase fromSources(Map<String, String> sources) {
            Set<String> literals = new HashSet<>();
            Set<String> logKeys = new HashSet<>();
            List<Identifier> identifiers = new ArrayList<>();
            for (String path : sources.keySet().stream().sorted().toList()) {
                int slash = path.lastIndexOf('/');
                String packageName = slash < 0 ? "" : path.substring(0, slash).replace('/', '.');
                for (StringLiteral literal : StringLiteral.extract(sources.get(path))) {
                    String place = toSlashes(MAIN_JAVA.resolve(path)) + ":" + literal.line();
                    literals.add(literal.value());
                    identifiers.add(new Identifier(IdentifierKind.LITERAL, literal.value(), packageName, place));
                    for (String key : literal.logKeys()) {
                        logKeys.add(key);
                        identifiers.add(new Identifier(IdentifierKind.LOG_KEY, key, packageName, place));
                    }
                }
            }
            return new Codebase(
                    Map.of(), Set.of(), Set.copyOf(literals), Set.copyOf(logKeys), List.copyOf(identifiers));
        }

        private static void collectClasses(Map<String, Set<String>> membersByClass, List<Identifier> identifiers) {
            JavaClasses classes = new ClassFileImporter()
                    .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                    .importPackages(ROOT_PACKAGE);
            for (JavaClass javaClass : classes) {
                if (javaClass.isAnonymousClass() || javaClass.getSimpleName().equals("package-info")) {
                    continue;
                }
                String className = javaClass.getName();
                String packageName = javaClass.getPackageName();
                identifiers.add(
                        new Identifier(IdentifierKind.CLASS, javaClass.getSimpleName(), packageName, className));
                Set<String> members = new HashSet<>();
                Stream.concat(javaClass.getFields().stream(), javaClass.getMethods().stream())
                        .filter(member -> !member.getModifiers().contains(JavaModifier.SYNTHETIC)
                                && !member.getModifiers().contains(JavaModifier.BRIDGE)
                                && !member.getName().contains("$"))
                        .forEach(member -> {
                            if (members.add(member.getName())) {
                                identifiers.add(new Identifier(
                                        IdentifierKind.MEMBER,
                                        member.getName(),
                                        packageName,
                                        className + "#" + member.getName()));
                            }
                        });
                membersByClass.put(className, members);
                // 入れ子の型は「外側.内側」と書いてもよい
                membersByClass.putIfAbsent(className.replace('$', '.'), members);
            }
        }

        private static List<Path> files(Path dir, int depth, Predicate<String> fileName) {
            try (Stream<Path> paths = Files.walk(dir, depth)) {
                return paths.filter(Files::isRegularFile)
                        .filter(p -> fileName.test(p.getFileName().toString()))
                        .sorted()
                        .toList();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** YAML（複数の文書も可）を Spring の書き方の平らなキー（{@code a.b.c}、リストの要素は {@code a.b[0]}）にする。リストのキーそのものも含める。 */
        private static List<String> flattenYaml(Path file) {
            List<String> keys = new ArrayList<>();
            try (MappingIterator<JsonNode> documents =
                    YAML.readerFor(JsonNode.class).readValues(readString(file))) {
                while (documents.hasNext()) {
                    flatten(documents.next(), "", keys);
                }
            }
            return keys;
        }

        private static void flatten(JsonNode node, String key, List<String> keys) {
            if (node.isObject()) {
                for (Map.Entry<String, JsonNode> entry : node.properties()) {
                    flatten(entry.getValue(), key.isEmpty() ? entry.getKey() : key + "." + entry.getKey(), keys);
                }
            } else if (node.isArray()) {
                keys.add(key);
                for (int i = 0; i < node.size(); i++) {
                    flatten(node.get(i), key + "[" + i + "]", keys);
                }
            } else if (!key.isEmpty()) {
                keys.add(key);
            }
        }

        private static String toSlashes(Path path) {
            return path.toString().replace('\\', '/');
        }

        private static String readString(Path file) {
            try {
                return Files.readString(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** Java のソースの文字列リテラル（テキストブロックを含む）と、始まる行（1 始まり）。 */
    record StringLiteral(String value, int line) {

        /**
         * ログのキー。英字で始まり英字・数字・{@code _} だけからなる語で、直後に {@code =}（{@code ==} は除く）があり、直前が値の先頭か空白のもの。
         * 直前を先頭か空白に限るのは、URL の問い合わせのパラメーター（{@code ?notice=}、{@code &latitude=}）や値の中の等号（{@code a=b=c} の
         * {@code b}）をログのキーとしないため。
         */
        private static final Pattern LOG_KEY = Pattern.compile("(?<!\\S)([A-Za-z][A-Za-z0-9_]*)=(?!=)");

        /** 値の中のログのキー（{@code "... via={} station={}"} の {@code via}・{@code station}）を、現れた順に返す。 */
        List<String> logKeys() {
            List<String> keys = new ArrayList<>();
            Matcher matcher = LOG_KEY.matcher(value);
            while (matcher.find()) {
                keys.add(matcher.group(1));
            }
            return keys;
        }

        /** コメントと文字リテラルを飛ばして、文字列リテラルを現れた順に取り出す。値はエスケープを戻したもの。 */
        static List<StringLiteral> extract(String source) {
            List<StringLiteral> literals = new ArrayList<>();
            int line = 1;
            int i = 0;
            int length = source.length();
            while (i < length) {
                char c = source.charAt(i);
                int stop;
                if (source.startsWith("//", i)) {
                    int end = source.indexOf('\n', i);
                    stop = end < 0 ? length : end;
                } else if (source.startsWith("/*", i)) {
                    int end = source.indexOf("*/", i + 2);
                    stop = end < 0 ? length : end + 2;
                } else if (c == '\'') {
                    stop = Math.min(closing(source, i + 1, "'") + 1, length);
                } else if (source.startsWith("\"\"\"", i)) {
                    // テキストブロックの中身は、開く引用符の行の次の行から始まる
                    int start = source.indexOf('\n', i + 3) + 1;
                    int end = closing(source, start, "\"\"\"");
                    literals.add(new StringLiteral(unescape(source.substring(start, end)), line));
                    stop = Math.min(end + 3, length);
                } else if (c == '"') {
                    int end = closing(source, i + 1, "\"");
                    literals.add(new StringLiteral(unescape(source.substring(i + 1, end)), line));
                    stop = Math.min(end + 1, length);
                } else {
                    stop = i + 1;
                }
                line += newlines(source, i, stop);
                i = stop;
            }
            return literals;
        }

        /** 閉じる引用符の位置（エスケープされたものは飛ばす）。見つからなければ末尾。 */
        private static int closing(String source, int from, String quote) {
            int i = from;
            while (i < source.length()) {
                if (source.charAt(i) == '\\') {
                    i += 2;
                } else if (source.startsWith(quote, i)) {
                    return i;
                } else {
                    i++;
                }
            }
            return source.length();
        }

        private static int newlines(String source, int from, int to) {
            int count = 0;
            for (int i = from; i < to; i++) {
                if (source.charAt(i) == '\n') {
                    count++;
                }
            }
            return count;
        }

        private static String unescape(String raw) {
            StringBuilder value = new StringBuilder(raw.length());
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (c != '\\' || i + 1 == raw.length()) {
                    value.append(c);
                    continue;
                }
                char next = raw.charAt(++i);
                switch (next) {
                    case 'n' -> value.append('\n');
                    case 't' -> value.append('\t');
                    case 'r' -> value.append('\r');
                    case 's' -> value.append(' ');
                    case '\n' -> {} // テキストブロックの行の継続
                    default -> value.append(next);
                }
            }
            return value.toString();
        }
    }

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

        private static final String SPOTS_HEADER = """
                context: spots
                title: 釣り場
                module: com.letsgofishing.spots
                specs: [fishing-spot-map]
                scope:
                  packages: [com.letsgofishing.spots]
                  configPrefixes: [letsgofishing.spots]
                  tables: [fishing_spot]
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
        void 実在する場所だけなら成功する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("代用", "FALLBACK", "java:com.letsgofishing.conditions.SourceState#FALLBACK")
                            + term("海の条件を求める", "get", "java:com.letsgofishing.conditions.MarineConditionsUseCase#get")
                            + term("再取得を控える長さ", "failureBackoff", "config:letsgofishing.conditions.failure-backoff")
                            + term("Open-Meteo の波の予報", "openMeteoMarine", "log:open-meteo-marine")
                            + term("予報の期間の外", "outOfWindow", "error:conditions.out-of-window")
                            + term("潮位表の取得の経路", "via", "log-key:via")
                            + term("取得元の問題", "SourceProblem", "log-key:problem"));
            write("core.yaml", """
                    context: core
                    title: 共通
                    module: com.letsgofishing.core
                    specs: [app-foundation]
                    scope:
                      packages: [com.letsgofishing.core]
                      configPrefixes: [letsgofishing.web]
                      tables: []
                    terms:
                    """ + term("緯度", "latitude", "java:com.letsgofishing.core.Coordinates#latitude"));
            write("comparison.yaml", COMPARISON_HEADER + term("運用者", null));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 実在しない場所があれば用語と英語名と場所を示して失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("取得状態", "SourceStatus", "java:com.letsgofishing.conditions.SourceStatus")
                            + term("存在しない型", "NoSuchType", "java:com.letsgofishing.conditions.NoSuchType")
                            + term(
                                    "存在しない項目",
                                    "noSuchMember",
                                    "java:com.letsgofishing.conditions.SourceStatus#noSuchMember")
                            + term("存在しない設定", "noSuchKey", "config:letsgofishing.conditions.no-such-key")
                            + term("存在しないログ", "noSuchSource", "log:no-such-source")
                            + term("存在しないエラー", "noSuchError", "error:conditions.no-such-error")
                            + term("存在しないログのキー", "noSuchLogKey", "log-key:noSuchLogKey")
                            // URL の問い合わせのパラメーター（"/spots?notice="）はログのキーではない
                            + term("URL のパラメーター", "notice", "log-key:notice"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("存在しない型")
                    .hasMessageContaining("NoSuchType")
                    .hasMessageContaining("java:com.letsgofishing.conditions.NoSuchType")
                    .hasMessageContaining("java:com.letsgofishing.conditions.SourceStatus#noSuchMember")
                    .hasMessageContaining("config:letsgofishing.conditions.no-such-key")
                    .hasMessageContaining("log:no-such-source")
                    .hasMessageContaining("error:conditions.no-such-error")
                    .hasMessageContaining("log-key:noSuchLogKey")
                    .hasMessageContaining("log-key:notice")
                    .hasMessageNotContaining("取得状態");
        }

        @Test
        void 英語名が未定の用語は照合から除く() throws IOException {
            // 英語名が未定なのに場所がある誤りは GlossaryFormatTest が示す。ここでは場所の実在を問わない
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "未定の用語",
                                    null,
                                    avoid("source state", null),
                                    "java:com.letsgofishing.conditions.NoSuchType"));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 範囲の中の識別子に使わない語が現れれば語と場所を示して失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("source state", null),
                                    "java:com.letsgofishing.conditions.SourceStatus")
                            + termAvoiding(
                                    "再取得を控える長さ",
                                    "failureBackoff",
                                    avoid("failure backoff", null),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("conditions.yaml")
                    .hasMessageContaining("source state")
                    .hasMessageContaining("取得状態")
                    .hasMessageContaining("com.letsgofishing.conditions.SourceState")
                    .hasMessageContaining("failure backoff")
                    .hasMessageContaining("letsgofishing.conditions.failure-backoff");
        }

        @Test
        void 文字列リテラルの中の使わない語はファイルと行を示して失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("meteo marine", null),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("meteo marine")
                    .hasMessageContaining("「open-meteo-marine」")
                    .hasMessageContaining("OpenMeteoMarineClient.java:");
        }

        @Test
        void 範囲の外にだけ現れる使わない語では失敗しない() throws IOException {
            write(
                    "spots.yaml",
                    SPOTS_HEADER
                            + termAvoiding(
                                    "釣り場",
                                    "FishingSpot",
                                    avoid("source state", null),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 使わない語の範囲が全体なら範囲の外でも失敗する() throws IOException {
            write(
                    "spots.yaml",
                    SPOTS_HEADER
                            + termAvoiding(
                                    "釣り場",
                                    "FishingSpot",
                                    avoid("source state", "scope: all"),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("source state")
                    .hasMessageContaining("com.letsgofishing.conditions.SourceState");
        }

        @Test
        void 完全一致の語は識別子全体と一致したときだけ当たる() throws IOException {
            // 単語の列なら当たる語（open-meteo は open-meteo-marine に含まれる）も、完全一致では当たらない
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("open-meteo", "match: exact") + avoid("Source", "match: exact"),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 完全一致の語が識別子全体と一致すれば失敗する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("open-meteo-marine", "match: exact") + avoid("SourceState", "match: exact"),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("open-meteo-marine")
                    .hasMessageContaining("OpenMeteoMarineClient.java:")
                    .hasMessageContaining("SourceState")
                    .hasMessageContaining("com.letsgofishing.conditions.SourceState");
        }

        @Test
        void 完全一致の語が範囲の中のログのキーと一致すれば失敗する() throws IOException {
            // 文字列リテラル全体（"JMA tide table is malformed: ... via={} ..."）とは一致しないが、ログのキーとは一致する
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER + termAvoiding("潮位表の取得の経路", "via", avoid("via", "match: exact"), "log-key:via"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("使わない語 \"via\"（完全一致）がログのキー「via」に現れています")
                    .hasMessageContaining("TideTableSource.java:");
        }

        @Test
        void 範囲の外にだけ現れるログのキーでは失敗しない() throws IOException {
            write(
                    "spots.yaml",
                    SPOTS_HEADER
                            + termAvoiding(
                                    "釣り場",
                                    "FishingSpot",
                                    avoid("via", "match: exact"),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 改名した元のログのキーがコードに残れば失敗する() throws IOException {
            // 本番のコードはすでに via= なので、origin= を書いたソースから集めた材料で確かめる
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding("潮位表の取得の経路", "via", avoid("origin", "match: exact"), "log-key:via"));
            Codebase codebase = Codebase.fromSources(Map.of(
                    "com/letsgofishing/conditions/application/TideTableSource.java",
                    "class TideTableSource { String m = \"malformed: source=jma-tide-table origin={} station={}\"; }",
                    "com/letsgofishing/spots/Other.java",
                    "class Other { String m = \"origin={}\"; }"));

            List<String> problems = problems(GlossaryLoader.loadAll(dir), codebase);

            // 材料のソースに via= は無いので、場所が見つからない誤りも出る。使わない語の誤りは範囲の中（conditions）の 1 件だけ
            assertThat(problems).anyMatch(p -> p.endsWith("コード上の場所が見つかりません: log-key:via"));
            List<String> avoidedProblems =
                    problems.stream().filter(p -> p.contains("使わない語")).toList();
            assertThat(avoidedProblems).hasSize(1);
            assertThat(avoidedProblems.getFirst())
                    .contains("使わない語 \"origin\"（完全一致）がログのキー「origin」に現れています")
                    .contains("com/letsgofishing/conditions/application/TideTableSource.java:1");
        }

        @Test
        void 照合の対象を絞らない完全一致の語は同じ名前のJavaの要素にも当たる() throws IOException {
            // 本番のコードには record の要素 TideInfo#station がある（ログのキー station= は R26 で stationCode= にした）
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "潮位観測地点",
                                    "TideStation",
                                    avoid("station", "match: exact"),
                                    "java:com.letsgofishing.conditions.domain.TideStation"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("使わない語 \"station\"（完全一致）が項目・メソッド・列挙値「station」に現れています")
                    .hasMessageContaining("com.letsgofishing.conditions.TideInfo#station");
        }

        @Test
        void 照合の対象をログのキーに絞った語は同じ名前のJavaの要素には当たらない() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "潮位観測地点",
                                    "TideStation",
                                    avoid("station", "match: exact\n        target: log-key"),
                                    "java:com.letsgofishing.conditions.domain.TideStation"));

            assertThatCode(() -> assertConsistent(dir)).doesNotThrowAnyException();
        }

        @Test
        void 照合の対象をログのキーに絞った完全一致の語はログのキーにだけ当たる() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "潮位観測地点コード",
                                    "tideStationCode",
                                    avoid("station", "match: exact\n        target: log-key"),
                                    "log-key:stationCode"));
            // 文字列リテラル全体が "station" のもの（ログのキーではない）には当たらない
            Codebase codebase = Codebase.fromSources(Map.of(
                    "com/letsgofishing/conditions/application/TideTableSource.java",
                    "class TideTableSource { String a = \"malformed: station={} year={}\"; String b = \"station\";"
                            + " String c = \"stationCode={}\"; }"));

            List<String> problems = problems(GlossaryLoader.loadAll(dir), codebase);

            assertThat(problems)
                    .singleElement()
                    .asString()
                    .contains("使わない語 \"station\"（完全一致）がログのキー「station」に現れています")
                    .contains("com/letsgofishing/conditions/application/TideTableSource.java:1");
        }

        @Test
        void 照合の対象をログのキーに絞った単語の列の語はログのキーとだけ照合する() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "潮位観測地点コード",
                                    "tideStationCode",
                                    avoid("station code", "target: log-key"),
                                    "log-key:stationCode"));
            Codebase codebase = Codebase.fromSources(Map.of(
                    "com/letsgofishing/conditions/application/TideTableSource.java",
                    "class TideTableSource { String a = \"read: stationCode={}\"; String b = \"station code\"; }"));

            List<String> problems = problems(GlossaryLoader.loadAll(dir), codebase);

            // 絞らなければ文字列リテラル 2 つに当たる。絞ればログのキー stationCode の 1 件だけ
            assertThat(problems)
                    .singleElement()
                    .asString()
                    .contains("使わない語 \"station code\"（単語の列）がログのキー「stationCode」に現れています");
        }

        @Test
        void 同じ語を単語の列で照合すると完全一致より広く当たる() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("open-meteo", null),
                                    "java:com.letsgofishing.conditions.SourceStatus"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("open-meteo")
                    .hasMessageContaining("「open-meteo-marine」");
        }

        @Test
        void 誤りを最初の1件で止めずにすべてのファイルについてまとめて示す() throws IOException {
            write(
                    "conditions.yaml",
                    CONDITIONS_HEADER
                            + term("存在しない型", "NoSuchType", "java:com.letsgofishing.conditions.NoSuchType")
                            + termAvoiding(
                                    "取得状態",
                                    "SourceStatus",
                                    avoid("source state", null),
                                    "java:com.letsgofishing.conditions.SourceStatus"));
            write("spots.yaml", SPOTS_HEADER + term("存在しない設定", "noSuchKey", "config:letsgofishing.spots.no-such-key"));

            assertThatThrownBy(() -> assertConsistent(dir))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("java:com.letsgofishing.conditions.NoSuchType")
                    .hasMessageContaining("source state")
                    .hasMessageContaining("spots.yaml")
                    .hasMessageContaining("config:letsgofishing.spots.no-such-key");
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
                    """.formatted(
                            ja, en == null ? "null" : "\"" + en + "\"", ja, codeYaml, avoid == null ? " []" : avoid);
        }

        private void write(String fileName, String yaml) throws IOException {
            Path schema = dir.resolve("schema.json");
            if (Files.notExists(schema)) {
                Files.copy(SCHEMA, schema);
            }
            Files.writeString(dir.resolve(fileName), yaml, StandardCharsets.UTF_8);
        }
    }

    /** ソースから文字列リテラルを取り出すしかた（ログのソース名とエラーコードの照合の材料）。 */
    @Nested
    class 文字列リテラルの取り出し {

        @Test
        void コメントと文字リテラルの中の引用符は読まない() {
            String source = """
                    // "in-line-comment"
                    /* "block-comment"
                       "second-line" */
                    char quote = '"';
                    String a = "jma-tide-table";
                    """;

            assertThat(StringLiteral.extract(source)).containsExactly(new StringLiteral("jma-tide-table", 5));
        }

        @Test
        void エスケープを戻し行を数える() {
            String source = "String a = \"say \\\"hi\\\"\";\nString b = \"x\\\\\"; String c = \"y\";\n";

            assertThat(StringLiteral.extract(source))
                    .containsExactly(
                            new StringLiteral("say \"hi\"", 1), new StringLiteral("x\\", 2), new StringLiteral("y", 2));
        }

        @Test
        void ログのキーは先頭か空白の後の英字で始まる語の直後に等号があるもの() {
            assertThat(new StringLiteral(
                                    "JMA tide table is malformed: source=jma-tide-table problem={} via={} detail={}", 1)
                            .logKeys())
                    .containsExactly("source", "problem", "via", "detail");
            assertThat(new StringLiteral("stationCode=", 1).logKeys()).containsExactly("stationCode");
            assertThat(new StringLiteral(" year=", 1).logKeys()).containsExactly("year");
            // URL の問い合わせのパラメーター、数字で始まる語、値の中の等号、比較の等号はログのキーにしない
            assertThat(new StringLiteral("/spots?notice=", 1).logKeys()).isEmpty();
            assertThat(new StringLiteral("&latitude=1", 1).logKeys()).isEmpty();
            assertThat(new StringLiteral("1st=x a=b=c p==q", 1).logKeys()).containsExactly("a");
        }

        @Test
        void テキストブロックは開く引用符の次の行からを値にする() {
            String source = "String sql = \"\"\"\n    SELECT lat_key\n    \"\"\";\nString after = \"after\";\n";

            assertThat(StringLiteral.extract(source))
                    .containsExactly(new StringLiteral("    SELECT lat_key\n    ", 1), new StringLiteral("after", 4));
        }
    }
}
