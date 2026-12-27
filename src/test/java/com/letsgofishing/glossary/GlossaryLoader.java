package com.letsgofishing.glossary;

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
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * 用語集の正本（{@code <dir>/*.yaml}）を読み、スキーマ（{@code <dir>/schema.json}）で検査してから、モデル（{@link Glossary}）にする（ubiquitous-language 要件 1.2、1.4、2.2）。
 *
 * <ul>
 *   <li>YAML は jackson-dataformat-yaml（内部は snakeyaml-engine）で YAML 1.2 として読む。{@code NO}・{@code ON} は真偽値にならず文字列のまま
 *   <li>重複したキーは {@link StreamReadFeature#STRICT_DUPLICATE_DETECTION} で誤りにする（後の値で黙って上書きしない）
 *   <li>誤りは最初の 1 件で止めず、すべてのファイルの誤りを、ファイル名・用語の日本語・項目を並べた 1 つの {@link AssertionError} にまとめる
 * </ul>
 */
final class GlossaryLoader {

    /** 用語集の正本と生成した文書を置くディレクトリ。テストの作業ディレクトリ（プロジェクトの直下）からの相対パス。 */
    static final Path GLOSSARY_DIR = Path.of("docs/glossary");

    static final String SCHEMA_FILE = "schema.json";

    private static final YAMLMapper YAML = YAMLMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    private GlossaryLoader() {}

    /** ディレクトリの YAML をファイル名の順にすべて読む。誤りが 1 つでもあれば、すべての誤りを示す {@link AssertionError} を投げる。 */
    static List<GlossaryFile> loadAll(Path dir) {
        Schema schema = loadSchema(dir.resolve(SCHEMA_FILE));
        List<String> errors = new ArrayList<>();
        List<GlossaryFile> files = new ArrayList<>();
        for (Path path : yamlFiles(dir)) {
            List<String> fileErrors = new ArrayList<>();
            GlossaryFile file = load(path, schema, fileErrors);
            if (fileErrors.isEmpty() && file != null) {
                files.add(file);
            }
            errors.addAll(fileErrors);
        }
        if (!errors.isEmpty()) {
            throw new AssertionError(
                    "用語集（" + dir + "）に誤りが " + errors.size() + " 件あります:\n  - " + String.join("\n  - ", errors));
        }
        return List.copyOf(files);
    }

    private static Schema loadSchema(Path path) {
        String text = readString(path);
        // $id を付けたスキーマをその $id でレジストリに登録する（$id の URL を取りに行かない）
        String id = JsonMapper.shared().readTree(text).path("$id").asString();
        if (id.isEmpty()) {
            throw new IllegalStateException(path + " に $id がありません");
        }
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12, builder -> builder.schemas(Map.of(id, text)));
        return registry.getSchema(SchemaLocation.of(id));
    }

    private static List<Path> yamlFiles(Path dir) {
        try (Stream<Path> paths = Files.list(dir)) {
            return paths.filter(p -> p.getFileName().toString().endsWith(".yaml"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static @Nullable GlossaryFile load(Path path, Schema schema, List<String> errors) {
        String fileName = path.getFileName().toString();
        JsonNode root;
        try {
            root = YAML.readTree(readString(path));
        } catch (JacksonException e) {
            // 重複したキーもここに来る。行と列は 1 始まり
            TokenStreamLocation location = e.getLocation();
            String where = location == null ? "" : " %d 行 %d 列".formatted(location.getLineNr(), location.getColumnNr());
            errors.add("%s%s: YAML を読めません: %s".formatted(fileName, where, e.getOriginalMessage()));
            return null;
        }
        if (root == null || root.isMissingNode()) {
            errors.add(fileName + ": 中身が空です");
            return null;
        }
        List<Error> schemaErrors = schema.validate(root);
        if (!schemaErrors.isEmpty()) {
            schemaErrors.forEach(error -> errors.add(describe(fileName, root, error)));
            return null;
        }
        GlossaryFile file = toModel(fileName, root, errors);
        String expectedContext = fileName.substring(0, fileName.length() - ".yaml".length());
        if (!file.context().equals(expectedContext)) {
            errors.add("%s の context: ファイル名と同じ \"%s\" にしてください（値: \"%s\"）"
                    .formatted(fileName, expectedContext, file.context()));
        }
        return file;
    }

    /**
     * スキーマの誤りを「ファイル名 用語「日本語」の 項目: 内容（値）」の形にする。誤りの位置（JSON Pointer の {@code /terms/{i}/...}）を用語の
     * {@code ja} に読み替える。
     */
    private static String describe(String fileName, JsonNode root, Error error) {
        NodePath location = error.getInstanceLocation();
        List<Object> elements = new ArrayList<>();
        for (int i = 0; i < location.getNameCount(); i++) {
            elements.add(location.getElement(i));
        }
        String subject = fileName;
        if (elements.size() >= 2 && "terms".equals(elements.get(0)) && elements.get(1) instanceof Integer index) {
            JsonNode ja = root.path("terms").path(index).path("ja");
            subject += ja.isString() ? " 用語「" + ja.stringValue() + "」" : " 用語 terms[" + index + "]（ja なし）";
            elements = elements.subList(2, elements.size());
        }
        // required・additionalProperties などは、位置が親の項目で、対象の項目名は property に入る
        String property = error.getProperty();
        if (property != null && (elements.isEmpty() || !property.equals(elements.getLast()))) {
            elements = new ArrayList<>(elements);
            elements.add(property);
        }
        String item = elements.isEmpty() ? "（ファイル全体）" : itemPath(elements);
        JsonNode instance = error.getInstanceNode();
        String value = instance != null && instance.isValueNode() ? "（値: " + instance + "）" : "";
        return "%s の %s: %s%s".formatted(subject, item, error.getMessage(), value);
    }

    private static String itemPath(List<Object> elements) {
        StringBuilder path = new StringBuilder();
        for (Object element : elements) {
            if (element instanceof Integer index) {
                path.append('[').append(index).append(']');
            } else {
                if (!path.isEmpty()) {
                    path.append('.');
                }
                path.append(element);
            }
        }
        return path.toString();
    }

    // ---- スキーマで検査した後の JsonNode からモデルを作る（必須の項目と型はスキーマが保証する） ----

    private static GlossaryFile toModel(String fileName, JsonNode root, List<String> errors) {
        JsonNode scope = root.get("scope");
        return new GlossaryFile(
                root.get("context").stringValue(),
                root.get("title").stringValue(),
                nullableString(root.get("module")),
                strings(root.get("specs")),
                new Scope(
                        strings(scope.get("packages")),
                        strings(scope.get("configPrefixes")),
                        strings(scope.get("tables"))),
                list(root.get("terms"), term -> toTerm(fileName, term, errors)));
    }

    private static Term toTerm(String fileName, JsonNode node, List<String> errors) {
        String ja = node.get("ja").stringValue();
        List<CodeLocation> code = new ArrayList<>();
        for (String notation : strings(node.get("code"))) {
            CodeLocation.parse(notation)
                    .ifPresentOrElse(
                            code::add,
                            () -> errors.add(
                                    "%s 用語「%s」の code: コード上の場所の書式に合いません（値: \"%s\"）".formatted(fileName, ja, notation)));
        }
        return new Term(
                ja,
                nullableString(node.get("en")),
                node.get("definition").stringValue(),
                TermKind.fromYaml(node.get("kind").stringValue()),
                Exposure.fromYaml(node.get("exposure").stringValue()),
                List.copyOf(code),
                list(node.get("avoid"), GlossaryLoader::toAvoidedWord),
                list(
                        node.get("legacyNames"),
                        n -> new LegacyName(
                                n.get("name").stringValue(), n.get("where").stringValue())));
    }

    private static AvoidedWord toAvoidedWord(JsonNode node) {
        AvoidScope scope = "all".equals(node.path("scope").asString()) ? AvoidScope.ALL : AvoidScope.CONTEXT;
        AvoidMatch match = "exact".equals(node.path("match").asString()) ? AvoidMatch.EXACT : AvoidMatch.TOKENS;
        AvoidTarget target = "log-key".equals(node.path("target").asString()) ? AvoidTarget.LOG_KEY : AvoidTarget.ANY;
        return new AvoidedWord(node.get("word").stringValue(), node.get("note").stringValue(), scope, match, target);
    }

    private static @Nullable String nullableString(JsonNode node) {
        return node.isNull() ? null : node.stringValue();
    }

    private static List<String> strings(JsonNode array) {
        return list(array, JsonNode::stringValue);
    }

    private static <T> List<T> list(JsonNode array, Function<JsonNode, T> mapper) {
        return array.values().stream().map(mapper).toList();
    }

    private static String readString(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
