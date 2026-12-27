package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.STRING;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 人が読む用語集の文書（{@code docs/glossary/*.md}）が、正本の YAML から生成した内容と一致することを確かめる（ubiquitous-language 要件 2.3、2.4）。
 *
 * <p>ずれていれば、{@code ./gradlew generateGlossaryDocs} の実行を案内して失敗する。このテストはファイルを書き換えない。
 */
class GlossaryDocumentsUpToDateTest {

    @Test
    void 文書が正本から生成した内容と一致する() {
        var expected = GlossaryMarkdownRenderer.renderAll(GlossaryLoader.loadAll(GlossaryLoader.GLOSSARY_DIR));

        assertUpToDate(GlossaryLoader.GLOSSARY_DIR, expected);
    }

    /** ずれが 1 つでもあれば、すべてのずれと、生成のタスクの実行の案内を示す {@link AssertionError} を投げる。 */
    static void assertUpToDate(Path dir, Map<String, String> expected) {
        List<String> differences = differences(dir, expected);
        if (!differences.isEmpty()) {
            throw new AssertionError("用語集の文書（" + dir + "）が正本の YAML から生成した内容と一致しません:\n  - "
                    + String.join("\n  - ", differences)
                    + "\n`" + GlossaryMarkdownRenderer.GENERATE_COMMAND + "` を実行して、生成した文書を YAML と一緒に commit してください。");
        }
    }

    /**
     * 生成するはずの文書（ファイル名と内容）と、ディレクトリにある Markdown を比べ、ずれを並べる。改行は {@code \r\n} を {@code \n} にそろえて比べる
     * （checkout の設定で改行が変わっても誤検出しない）。正本に対応しない Markdown が残っていることもずれとする。
     */
    static List<String> differences(Path dir, Map<String, String> expected) {
        List<String> differences = new ArrayList<>();
        for (Map.Entry<String, String> document : new TreeMap<>(expected).entrySet()) {
            Path path = dir.resolve(document.getKey());
            if (!Files.exists(path)) {
                differences.add(document.getKey() + ": 文書がありません");
                continue;
            }
            String actual = normalize(readString(path));
            String wanted = normalize(document.getValue());
            if (!actual.equals(wanted)) {
                differences.add(document.getKey() + ": " + firstDifference(wanted, actual));
            }
        }
        for (Path path : markdownFiles(dir)) {
            String fileName = path.getFileName().toString();
            if (!expected.containsKey(fileName)) {
                differences.add(fileName + ": 対応する正本の YAML がありません（生成し直すと消えます）");
            }
        }
        return differences;
    }

    private static String firstDifference(String wanted, String actual) {
        List<String> wantedLines = wanted.lines().toList();
        List<String> actualLines = actual.lines().toList();
        int line = 0;
        while (line < wantedLines.size()
                && line < actualLines.size()
                && wantedLines.get(line).equals(actualLines.get(line))) {
            line++;
        }
        return "%d 行目が違います（生成した内容: %s、今の内容: %s）"
                .formatted(line + 1, lineOrEnd(wantedLines, line), lineOrEnd(actualLines, line));
    }

    private static String lineOrEnd(List<String> lines, int index) {
        return index < lines.size() ? "\"" + lines.get(index) + "\"" : "（文書の終わり）";
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n");
    }

    private static List<Path> markdownFiles(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String readString(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** ずれの判定そのものを、一時ディレクトリで確かめる。 */
    @Nested
    class ずれの判定 {

        private static final Map<String, String> EXPECTED =
                Map.of("README.md", "# 用語集\n\n索引\n", "conditions.md", "# 海の条件\n\n| a | b |\n");

        @TempDir
        Path dir;

        @Test
        void 書き出した直後はずれがない() {
            GlossaryDocumentationTest.writeAll(dir, EXPECTED);

            assertThat(differences(dir, EXPECTED)).isEmpty();
        }

        @Test
        void 書き出した文書は改行がLFで末尾の改行は1つ() throws IOException {
            GlossaryDocumentationTest.writeAll(dir, EXPECTED);

            byte[] bytes = Files.readAllBytes(dir.resolve("conditions.md"));
            assertThat(new String(bytes, StandardCharsets.UTF_8)).isEqualTo("# 海の条件\n\n| a | b |\n");
        }

        @Test
        void 改行がCRLFでも内容が同じならずれとしない() throws IOException {
            write("README.md", "# 用語集\r\n\r\n索引\r\n");
            write("conditions.md", "# 海の条件\r\n\r\n| a | b |\r\n");

            assertThat(differences(dir, EXPECTED)).isEmpty();
        }

        @Test
        void 内容が違えばファイル名と最初に違う行を示す() throws IOException {
            write("README.md", "# 用語集\n\n索引\n");
            write("conditions.md", "# 海の条件\n\n| a | 手で直した |\n");

            assertThat(differences(dir, EXPECTED))
                    .singleElement(STRING)
                    .contains("conditions.md")
                    .contains("3 行目")
                    .contains("| a | b |")
                    .contains("| a | 手で直した |");
        }

        @Test
        void 文書が無ければ示す() throws IOException {
            write("README.md", "# 用語集\n\n索引\n");

            assertThat(differences(dir, EXPECTED))
                    .singleElement(STRING)
                    .contains("conditions.md")
                    .contains("ありません");
        }

        @Test
        void 正本に対応しない文書が残っていれば示す() throws IOException {
            GlossaryDocumentationTest.writeAll(dir, EXPECTED);
            write("spots.md", "# 釣り場\n");

            assertThat(differences(dir, EXPECTED))
                    .singleElement(STRING)
                    .contains("spots.md")
                    .contains("正本");
        }

        @Test
        void 書き出すと正本に対応しない文書を消す() throws IOException {
            write("spots.md", "# 釣り場\n");

            GlossaryDocumentationTest.writeAll(dir, EXPECTED);

            assertThat(dir.resolve("spots.md")).doesNotExist();
            assertThat(differences(dir, EXPECTED)).isEmpty();
        }

        @Test
        void ずれがあれば生成のタスクの実行を案内して失敗する() throws IOException {
            write("README.md", "# 古い索引\n");

            assertThatThrownBy(() -> assertUpToDate(dir, EXPECTED))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("README.md")
                    .hasMessageContaining("conditions.md")
                    .hasMessageContaining("./gradlew generateGlossaryDocs");
        }

        private void write(String fileName, String content) throws IOException {
            Files.writeString(dir.resolve(fileName), content, StandardCharsets.UTF_8);
        }
    }
}
