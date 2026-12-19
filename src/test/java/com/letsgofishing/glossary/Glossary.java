package com.letsgofishing.glossary;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * 用語集のモデル。正本は {@code docs/glossary/<コンテキスト>.yaml} で、形は {@code docs/glossary/schema.json} が定める（ADR-0019）。
 *
 * <p>{@link GlossaryLoader} がスキーマで検査してから作るので、ここでは値の検査をしない。
 */
final class Glossary {

    private Glossary() {}

    /** コンテキストごとのファイル。{@code module} はコードを持たないコンテキスト（comparison）では null。 */
    record GlossaryFile(
            String context, String title, @Nullable String module, List<String> specs, Scope scope, List<Term> terms) {}

    /** 使わない語を照合する既定の範囲。comparison は空。 */
    record Scope(List<String> packages, List<String> configPrefixes, List<String> tables) {}

    /** 用語。{@code en} は英語名が未定なら null（そのときは {@code code} も空）。 */
    record Term(
            String ja,
            @Nullable String en,
            String definition,
            TermKind kind,
            Exposure exposure,
            List<CodeLocation> code,
            List<AvoidedWord> avoid,
            List<LegacyName> legacyNames) {}

    /** 用語の種類。期間（幅）と期限（時点）を区別する。 */
    enum TermKind {
        /** 期間（長さ） */
        DURATION("duration"),
        /** 期限・時刻（時点） */
        INSTANT("instant"),
        /** それ以外 */
        CONCEPT("concept");

        private final String yamlValue;

        TermKind(String yamlValue) {
            this.yamlValue = yamlValue;
        }

        String yamlValue() {
            return yamlValue;
        }

        static TermKind fromYaml(String value) {
            return fromYamlValue(values(), TermKind::yamlValue, value);
        }
    }

    /** 公開の範囲。名前に依存している相手の段階で、改名の進め方が変わる。 */
    enum Exposure {
        /** 内部 */
        INTERNAL("internal"),
        /** 運用（設定キー、DB、ログなど自分たちの運用が依存する） */
        OPERATIONAL("operational"),
        /** 外部契約 */
        EXTERNAL_CONTRACT("external-contract");

        private final String yamlValue;

        Exposure(String yamlValue) {
            this.yamlValue = yamlValue;
        }

        String yamlValue() {
            return yamlValue;
        }

        static Exposure fromYaml(String value) {
            return fromYamlValue(values(), Exposure::yamlValue, value);
        }
    }

    /**
     * コード上の場所。YAML では {@code 種類:名前} の文字列で書く（{@code java:クラス#項目}、{@code config:キー}、{@code db:テーブル.列}、
     * {@code db-value:テーブル.列=値}、{@code log:ソース名}、{@code log-key:キー}、{@code error:コード}）。
     */
    sealed interface CodeLocation {

        /** YAML に書く形（{@code 種類:名前}）。 */
        String notation();

        /** クラス（{@code member} が null）か、その項目・record の要素・メソッド・列挙値。 */
        record JavaMember(String className, @Nullable String member) implements CodeLocation {
            @Override
            public String notation() {
                return "java:" + className + (member == null ? "" : "#" + member);
            }
        }

        /** {@code application.yml} を平らにした設定キー。 */
        record ConfigKey(String key) implements CodeLocation {
            @Override
            public String notation() {
                return "config:" + key;
            }
        }

        /** テーブル（{@code column} が null）か列。 */
        record DbObject(String table, @Nullable String column) implements CodeLocation {
            @Override
            public String notation() {
                return "db:" + table + (column == null ? "" : "." + column);
            }
        }

        /** 列の CHECK 制約にある値。 */
        record DbValue(String table, String column, String value) implements CodeLocation {
            @Override
            public String notation() {
                return "db-value:" + table + "." + column + "=" + value;
            }
        }

        /** ログのソース名。 */
        record LogSource(String name) implements CodeLocation {
            @Override
            public String notation() {
                return "log:" + name;
            }
        }

        /** ログの 1 行に並ぶ {@code キー=値} のキー（{@code via=} の {@code via}）。英字で始まり、英字・数字・{@code _} だけからなる。 */
        record LogKey(String key) implements CodeLocation {
            @Override
            public String notation() {
                return "log-key:" + key;
            }
        }

        /** エラーコード。 */
        record ErrorCode(String code) implements CodeLocation {
            @Override
            public String notation() {
                return "error:" + code;
            }
        }

        /** {@code 種類:名前} の文字列を読む。書式に合わなければ空。 */
        static Optional<CodeLocation> parse(String notation) {
            int colon = notation.indexOf(':');
            if (colon < 0) {
                return Optional.empty();
            }
            String kind = notation.substring(0, colon);
            String name = notation.substring(colon + 1);
            if (name.isEmpty()) {
                return Optional.empty();
            }
            return switch (kind) {
                case "java" -> splitOnce(name, '#', JavaMember::new);
                case "config" -> Optional.of(new ConfigKey(name));
                case "db" -> splitOnce(name, '.', DbObject::new);
                case "db-value" -> parseDbValue(name);
                case "log" -> Optional.of(new LogSource(name));
                case "log-key" -> LOG_KEY.matcher(name).matches() ? Optional.of(new LogKey(name)) : Optional.empty();
                case "error" -> Optional.of(new ErrorCode(name));
                default -> Optional.empty();
            };
        }

        /** ログのキーの書式。{@code GlossaryCodeConsistencyTest} が文字列リテラルから集めるキーと同じ形。 */
        Pattern LOG_KEY = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");

        private static Optional<CodeLocation> parseDbValue(String name) {
            int equals = name.indexOf('=');
            if (equals < 0) {
                return Optional.empty();
            }
            String[] tableColumn = name.substring(0, equals).split("\\.", -1);
            String value = name.substring(equals + 1);
            if (tableColumn.length != 2 || tableColumn[0].isEmpty() || tableColumn[1].isEmpty() || value.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new DbValue(tableColumn[0], tableColumn[1], value));
        }

        /** 区切りの前と後（なければ null）に分けて場所を作る。区切りが 2 つ以上あるか、前後のどちらかが空なら空。 */
        private static Optional<CodeLocation> splitOnce(
                String name, char separator, BiFunction<String, @Nullable String, CodeLocation> factory) {
            int index = name.indexOf(separator);
            if (index < 0) {
                return Optional.of(factory.apply(name, null));
            }
            String head = name.substring(0, index);
            String tail = name.substring(index + 1);
            if (head.isEmpty() || tail.isEmpty() || tail.indexOf(separator) >= 0) {
                return Optional.empty();
            }
            return Optional.of(factory.apply(head, tail));
        }
    }

    /** 使わない語。{@code scope}・{@code match}・{@code target} は YAML で省くと {@code CONTEXT}・{@code TOKENS}・{@code ANY}。 */
    record AvoidedWord(String word, String note, AvoidScope scope, AvoidMatch match, AvoidTarget target) {}

    /** 使わない語を照合する範囲。CONTEXT はファイルの {@link Scope}、ALL は全体。 */
    enum AvoidScope {
        CONTEXT,
        ALL
    }

    /** 使わない語の照合のしかた。TOKENS は単語の列が連続して含まれれば当たり、EXACT は識別子全体と一致したときだけ当たる。 */
    enum AvoidMatch {
        TOKENS,
        EXACT
    }

    /**
     * 使わない語と照合する識別子の種類。ANY はすべての種類（クラス・項目・設定キー・文字列リテラル・ログのキー・DB の表名と列名）、LOG_KEY はログのキー（{@code
     * キー=値} のキー）だけ。元の名前が、ほかの種類の識別子では正当な名前として残る場合（ログのキーの {@code station} と record の要素の {@code station}）に絞る。
     */
    enum AvoidTarget {
        ANY,
        LOG_KEY
    }

    /** 変えられない旧名と、それが残る場所。 */
    record LegacyName(String name, String where) {}

    private static <E extends Enum<E>> E fromYamlValue(E[] values, Function<E, String> yamlValue, String value) {
        return Arrays.stream(values)
                .filter(e -> yamlValue.apply(e).equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("決められた値ではありません: " + value));
    }
}
