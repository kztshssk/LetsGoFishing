package com.letsgofishing.glossary;

import com.letsgofishing.glossary.Glossary.AvoidMatch;
import com.letsgofishing.glossary.Glossary.AvoidScope;
import com.letsgofishing.glossary.Glossary.AvoidTarget;
import com.letsgofishing.glossary.Glossary.AvoidedWord;
import com.letsgofishing.glossary.Glossary.Exposure;
import com.letsgofishing.glossary.Glossary.GlossaryFile;
import com.letsgofishing.glossary.Glossary.LegacyName;
import com.letsgofishing.glossary.Glossary.Scope;
import com.letsgofishing.glossary.Glossary.Term;
import com.letsgofishing.glossary.Glossary.TermKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用語集のモデルから、人が読む Markdown を作る。
 *
 * <p>純粋な関数で、同じ入力から同じ出力を作る（生成日時を入れない）。改行は {@code \n}、末尾の改行は 1 つ。
 *
 * <p>根拠: ubiquitous-language 要件 1.7、1.9、2.1、2.4
 */
final class GlossaryMarkdownRenderer {

    /** 索引の文書のファイル名。リポジトリを閲覧したときにディレクトリの表紙として表示される。 */
    static final String INDEX_FILE = "README.md";

    static final String GENERATE_COMMAND = "./gradlew generateGlossaryDocs";

    /** 英語名が null の用語の表示。モジュールを持たないコンテキスト（comparison）では、design で決めるまで未定。 */
    private static final String UNDECIDED = "未定（spot-comparison の design で決める）";

    /** 英語名が null の用語の表示。モジュールを持つコンテキストでは、コードに名前を持たない業務の概念（出典表示、利用者など）。 */
    private static final String NO_CODE_NAME = "なし（コードに名前を持たない）";

    private static final String NO_MODULE = "なし（コードを持たない）";

    private GlossaryMarkdownRenderer() {}

    /** 生成するすべての文書を、ファイル名（コンテキストごとの {@code <context>.md} と索引）の順に返す。 */
    static SortedMap<String, String> renderAll(List<GlossaryFile> files) {
        SortedMap<String, String> documents = new TreeMap<>();
        for (GlossaryFile file : files) {
            documents.put(documentFile(file), renderContext(file));
        }
        documents.put(INDEX_FILE, renderIndex(files));
        return documents;
    }

    /** コンテキストの文書。見出し、対応する spec、用語の表（用語は YAML に書いた順）。 */
    static String renderContext(GlossaryFile file) {
        List<String> lines = new ArrayList<>();
        lines.add("# %s（%s）".formatted(file.title(), file.context()));
        lines.add("");
        lines.add(generatedNotice("`" + file.context() + ".yaml`"));
        lines.add("");
        lines.add("- モジュール: " + module(file));
        lines.add("- この語を持つ spec: " + joinOrNone(file.specs(), Function.identity()));
        Scope scope = file.scope();
        lines.add("- 使わない語を照合する既定の範囲:");
        lines.add("  - パッケージ: " + joinOrNone(scope.packages(), GlossaryMarkdownRenderer::code));
        lines.add("  - 設定キーの接頭辞: " + joinOrNone(scope.configPrefixes(), GlossaryMarkdownRenderer::code));
        lines.add("  - テーブル: " + joinOrNone(scope.tables(), GlossaryMarkdownRenderer::code));
        lines.add("");
        lines.add("## 用語");
        lines.add("");
        if (file.terms().isEmpty()) {
            lines.add("用語はまだありません。");
        } else {
            lines.add(row("日本語", "英語名", "種類", "定義", "公開の範囲", "コード上の場所", "使わない語", "旧名"));
            lines.add(row("---", "---", "---", "---", "---", "---", "---", "---"));
            for (Term term : file.terms()) {
                lines.add(row(
                        cell(term.ja()),
                        englishName(file, term),
                        kind(term.kind()),
                        cell(term.definition()),
                        exposure(term.exposure()),
                        cells(term.code(), location -> code(location.notation())),
                        cells(term.avoid(), GlossaryMarkdownRenderer::avoidedWord),
                        cells(term.legacyNames(), GlossaryMarkdownRenderer::legacyName)));
            }
        }
        return toDocument(lines);
    }

    /** 索引の文書。コンテキストと spec と module の対応の表、各文書へのリンク、生成物であることの注記。 */
    static String renderIndex(List<GlossaryFile> files) {
        List<GlossaryFile> sorted = files.stream()
                .sorted(Comparator.comparing(GlossaryFile::context))
                .toList();
        List<String> lines = new ArrayList<>();
        lines.add("# 用語集（ユビキタス言語）");
        lines.add("");
        lines.add("業務の概念ごとに、日本語の用語（正）・英語名・定義を、境界づけられたコンテキストごとに決めた一覧です（ADR-0019）。");
        lines.add("");
        lines.add(generatedNotice("`<コンテキスト>.yaml`"));
        lines.add("");
        lines.add("## 使い方");
        lines.add("");
        lines.add("- 正本はコンテキストごとの YAML（`<コンテキスト>.yaml`）で、形は `schema.json` が定めます。AI は YAML を読みます");
        lines.add("- 用語の日本語は requirements のフェーズで、英語名とコード上の場所は design のフェーズで YAML に書き足します");
        lines.add("- 命名の規約（訳し方、改名の規則、DB の命名規則）は `.kiro/steering/naming.md` にあります");
        lines.add("- YAML を変えたら `" + GENERATE_COMMAND + "` で文書を生成し直し、YAML と一緒に commit します");
        lines.add("");
        lines.add("## コンテキスト");
        lines.add("");
        if (sorted.isEmpty()) {
            lines.add("用語集のファイルはまだありません。");
        } else {
            lines.add(row("コンテキスト", "表示名", "モジュール", "spec", "用語の数"));
            lines.add(row("---", "---", "---", "---", "---:"));
            for (GlossaryFile file : sorted) {
                lines.add(row(
                        link(file),
                        cell(file.title()),
                        module(file),
                        joinOrNone(file.specs(), Function.identity()),
                        String.valueOf(file.terms().size())));
            }
            lines.add("");
            lines.add("## spec ごとのコンテキスト");
            lines.add("");
            lines.add(row("spec", "コンテキスト"));
            lines.add(row("---", "---"));
            for (String spec : new TreeSet<>(
                    sorted.stream().flatMap(file -> file.specs().stream()).toList())) {
                lines.add(row(
                        spec,
                        sorted.stream()
                                .filter(file -> file.specs().contains(spec))
                                .map(GlossaryMarkdownRenderer::link)
                                .collect(Collectors.joining("、"))));
            }
        }
        return toDocument(lines);
    }

    static String documentFile(GlossaryFile file) {
        return file.context() + ".md";
    }

    private static String generatedNotice(String source) {
        return "> この文書は生成物です。手で直さず、正本の " + source + " を直して `" + GENERATE_COMMAND + "` を実行してください。";
    }

    private static String link(GlossaryFile file) {
        return "[%s](%s)".formatted(file.context(), documentFile(file));
    }

    private static String englishName(GlossaryFile file, Term term) {
        if (term.en() != null) {
            return code(term.en());
        }
        return file.module() == null ? UNDECIDED : NO_CODE_NAME;
    }

    private static String module(GlossaryFile file) {
        return file.module() == null ? NO_MODULE : code(file.module());
    }

    private static String kind(TermKind kind) {
        return switch (kind) {
            case DURATION -> "期間";
            case INSTANT -> "期限・時刻";
            case CONCEPT -> "概念";
        };
    }

    private static String exposure(Exposure exposure) {
        return switch (exposure) {
            case INTERNAL -> "内部";
            case OPERATIONAL -> "運用";
            case EXTERNAL_CONTRACT -> "外部契約";
        };
    }

    private static String avoidedWord(AvoidedWord avoided) {
        List<String> notes = new ArrayList<>();
        if (avoided.match() == AvoidMatch.EXACT) {
            notes.add("完全一致");
        }
        if (avoided.scope() == AvoidScope.ALL) {
            notes.add("全体");
        }
        if (avoided.target() == AvoidTarget.LOG_KEY) {
            notes.add("ログのキーだけ");
        }
        String qualifier = notes.isEmpty() ? "" : "（" + String.join("・", notes) + "）";
        return code(avoided.word()) + qualifier + "：" + cell(avoided.note());
    }

    private static String legacyName(LegacyName legacy) {
        return code(legacy.name()) + "（" + cell(legacy.where()) + "）";
    }

    private static <T> String joinOrNone(List<T> values, Function<T, String> format) {
        return values.isEmpty() ? "なし" : values.stream().map(format).collect(Collectors.joining("、"));
    }

    /** 表の 1 つのセルに複数の値を、セルの中の改行（{@code <br>}）で並べる。 */
    private static <T> String cells(List<T> values, Function<T, String> format) {
        return values.stream().map(format).collect(Collectors.joining("<br>"));
    }

    private static String code(String value) {
        return "`" + cell(value) + "`";
    }

    /** 表を崩さないよう、縦棒を逃がし、改行をセルの中の改行にする。 */
    private static String cell(String value) {
        return value.strip().replace("|", "\\|").replace("\r\n", "\n").replace("\n", "<br>");
    }

    private static String row(String... cells) {
        return "| " + String.join(" | ", cells) + " |";
    }

    private static String toDocument(List<String> lines) {
        return String.join("\n", lines) + "\n";
    }
}
