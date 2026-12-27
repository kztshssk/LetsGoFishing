package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 用語集の正本（{@code docs/glossary/*.yaml}）から、人が読む Markdown を {@code docs/glossary/} に書き出す（ubiquitous-language 要件 2.1、2.4）。
 *
 * <p>ソースツリーを書き換えるため、通常の {@code ./gradlew test} ではタグで除外し、{@code ./gradlew generateGlossaryDocs} だけで実行する。
 * 書き出した文書と正本のずれは、通常の test で {@link GlossaryDocumentsUpToDateTest} が検出する。
 */
@Tag("glossary-docs")
class GlossaryDocumentationTest {

    @Test
    void 正本からMarkdownを書き出す() {
        Path dir = GlossaryLoader.GLOSSARY_DIR;
        Map<String, String> documents = GlossaryMarkdownRenderer.renderAll(GlossaryLoader.loadAll(dir));

        writeAll(dir, documents);

        GlossaryDocumentsUpToDateTest.assertUpToDate(dir, documents);
    }

    /**
     * 文書を UTF-8 で書き出し、正本に対応しない Markdown（YAML を消したコンテキストの文書）を消す。内容の改行（{@code \n}）はそのまま書くので、
     * どの OS で生成しても同じバイト列になる。
     */
    static void writeAll(Path dir, Map<String, String> documents) {
        try {
            Files.createDirectories(dir);
            for (Path path : markdownFiles(dir)) {
                if (!documents.containsKey(path.getFileName().toString())) {
                    Files.delete(path);
                }
            }
            for (Map.Entry<String, String> document : documents.entrySet()) {
                assertThat(document.getKey()).as("文書のファイル名").endsWith(".md").doesNotContain("/", "\\");
                Files.writeString(dir.resolve(document.getKey()), document.getValue(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> markdownFiles(Path dir) throws IOException {
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.filter(p -> p.getFileName().toString().endsWith(".md")).toList();
        }
    }
}
