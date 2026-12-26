import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension

plugins {
    java
    jacoco
    checkstyle
    id("org.springframework.boot") version "4.1.3"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.diffplug.spotless") version "8.12.0"
    id("net.ltgt.errorprone") version "5.2.0"
}

group = "com.letsgofishing"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

// ---- E2E テスト（ADR-0017）----
// 別のソースセット（src/e2eTest/java）。test の依存と出力（TestcontainersConfiguration など）を引き継ぐ
val e2eTest: SourceSet = sourceSets.create("e2eTest") {
    compileClasspath += sourceSets.main.get().output + sourceSets.test.get().output
    runtimeClasspath += sourceSets.main.get().output + sourceSets.test.get().output
}
configurations[e2eTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[e2eTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())

// PlantUML はアプリにもテストにも入れず、図の変換だけに使う
val plantuml: Configuration = configurations.create("plantuml")

dependencyManagement {
    imports {
        mavenBom("org.springframework.modulith:spring-modulith-bom:2.1.3")
        mavenBom("org.jmolecules:jmolecules-bom:2025.0.3")
    }
}

dependencies {
    // 画面
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.webjars:webjars-locator-lite")
    runtimeOnly("org.webjars.npm:htmx.org:2.0.11")
    runtimeOnly("org.webjars.npm:leaflet:1.9.4")

    // 検証
    implementation("org.springframework.boot:spring-boot-starter-validation")

    // 永続化
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    // 運用
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")

    // モジュールの境界とアーキテクチャの表明
    implementation("org.springframework.modulith:spring-modulith-starter-core")
    implementation("org.jmolecules:jmolecules-hexagonal-architecture")
    implementation("org.jspecify:jspecify")

    // 天文計算（日の出・日の入り、月の位相）
    implementation("org.shredzone.commons:commons-suncalc:3.11")

    // テスト
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.4.2")
    testImplementation("org.jmolecules.integrations:jmolecules-archunit")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    // 用語集の検査と生成（ADR-0019）。YAML は Spring Boot の BOM が管理する版を使う
    testImplementation("tools.jackson.dataformat:jackson-dataformat-yaml")
    testImplementation("com.networknt:json-schema-validator:3.0.9")

    // E2E テスト（ADR-0017）
    "e2eTestImplementation"("com.microsoft.playwright:playwright:1.65.2")

    // アーキテクチャの図（PlantUML を SVG に変換する。ADR-0018）
    plantuml("net.sourceforge.plantuml:plantuml:1.2026.9")

    // コンパイル時の静的解析（ADR-0024）
    errorprone("com.google.errorprone:error_prone_core:2.54.0")
    errorprone("com.uber.nullaway:nullaway:0.14.4")
}

spotless {
    java {
        palantirJavaFormat("2.103.0")
        removeUnusedImports()
        forbidWildcardImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts")
        trimTrailingWhitespace()
        endWithNewline()
    }
}

// ---- マジックナンバーの検査（ADR-0032）----
// Checkstyle は MagicNumber だけを、本番のコード（src/main）だけで動かす。違反は check を落とす
checkstyle {
    toolVersion = "14.5.0"
    // 既定の config/checkstyle/ は運用者の設定ファイルの置き場（/config/、追跡しない）と重なるので、gradle/ の下に置く
    configDirectory = layout.projectDirectory.dir("gradle/checkstyle")
    sourceSets = listOf(project.sourceSets.main.get())
    isIgnoreFailures = false
    maxWarnings = 0
}

// ---- Javadoc の検査（ADR-0021）----
// 書いた Javadoc の誤り（壊れた参照、HTML の誤り、存在しない @param など）だけをコンパイルで検査する。書き忘れ（missing）は検査しない。
// javadoc タスクではなく javac で検査するのは、private のメンバーの Javadoc も対象にし、HTML を生成しないため
tasks.withType<JavaCompile>().configureEach {
    // -Xlint から 2 つを外す（ADR-0024）。serial: 例外クラスを Java の直列化で送り受けしないので、serialVersionUID は意味を持たない。
    // classfile: 依存のライブラリのクラスファイルの問題（例: commons-suncalc が参照する SpotBugs の注釈がクラスパスに無い）で、自分のコードでは直せない
    options.compilerArgs.addAll(listOf("-Xdoclint:all,-missing", "-Xlint:all,-serial,-classfile", "-Werror"))
    // Gradle のプロセスの中で javac を呼ぶと、Markdown の Javadoc（///）の誤りを検出しない（JDK 25 で確かめた）。別のプロセスで javac を動かす
    options.isFork = true
}

// ---- コンパイル時の静的解析（ADR-0024）----
// Error Prone の既定のチェックを本番とテストのコードに、NullAway を本番のコードだけに効かせる。
// 注釈の無い型は null にならないとみなし、null になりうる型だけに @Nullable を付ける（tech.md「型と null の扱い」）
tasks.withType<JavaCompile>().configureEach {
    val isMain = name == "compileJava"
    options.errorprone {
        check("NullAway", if (isMain) CheckSeverity.ERROR else CheckSeverity.OFF)
        option("NullAway:AnnotatedPackages", "com.letsgofishing")
        // テストメソッドの名前は日本語で書く（ADR-0021）。本番のコードの識別子は英語なので、本番では検査を残す
        if (!isMain) {
            disable("UnicodeInCode")
        }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

// ---- アーキテクチャの図（ADR-0018）----
// 出力先はソースツリーの中なので、通常の test では生成しない（タグで除外する）
val architectureDocsTag = "architecture-docs"
val architectureDocsDir = layout.projectDirectory.dir("docs/architecture/generated")

// ---- 用語集（ADR-0019）----
// 正本（YAML とスキーマ）と生成した Markdown は docs/glossary/ に置く。生成は通常の test では行わない（タグで除外する）
val glossaryDocsTag = "glossary-docs"
val glossaryDir = layout.projectDirectory.dir("docs/glossary")

tasks.test {
    useJUnitPlatform {
        excludeTags(architectureDocsTag, glossaryDocsTag)
    }
    // 用語集だけを変えても、検査（形式・生成物との一致・コードとの照合）が流れるようにする
    // ファイルの木として渡す（ディレクトリがまだ無いときも誤りにしない）
    inputs.files(fileTree(glossaryDir)).withPropertyName("glossary").withPathSensitivity(PathSensitivity.RELATIVE)
    finalizedBy(tasks.jacocoTestReport)
}

// ---- テストのカバレッジ（ADR-0028）----
// test のカバレッジを測り、レポート（HTML と XML）を build/reports/jacoco/test/ に作る。閾値でビルドは落とさない
jacoco {
    toolVersion = "0.8.16"
}

// 測るのは test だけ。E2E テストと、図・用語集を生成する Test のタスクには JaCoCo のエージェントを付けない
tasks.withType<Test>().configureEach {
    if (name != "test") {
        extensions.configure<JacocoTaskExtension> { isEnabled = false }
    }
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}

// 条件に合う行が続く区間ごとに、その区間の中だけを昇順に並べる。ほかの行の位置は変えない
fun sortConsecutiveLines(lines: List<String>, matches: (String) -> Boolean): List<String> {
    val result = mutableListOf<String>()
    val run = mutableListOf<String>()
    for (line in lines) {
        if (matches(line)) {
            run += line
        } else {
            result += run.sorted()
            run.clear()
            result += line
        }
    }
    result += run.sorted()
    return result
}

val generateArchitectureDocs = tasks.register<Test>("generateArchitectureDocs") {
    description = "Spring Modulith の Documenter で、モジュールの図（PlantUML）と Canvas を docs/architecture/generated/ に書き出す。"
    group = "documentation"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags(architectureDocsTag)
    }
    val outputDir = architectureDocsDir.asFile
    systemProperty("architecture.docs.dir", outputDir.absolutePath)
    // 毎回生成し直す（コードの変化を図に必ず反映する）
    outputs.upToDateWhen { false }
    doLast {
        // OS によらず同じ出力にする（Documenter は OS の改行コードで書き、末尾に改行を付けない）
        // 依存の線（Rel 行）の順は実行のたびに変わるので、連続する Rel 行を文字列の昇順に並べる
        outputDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val text = file.readText()
            val lines = text.replace("\r\n", "\n").removeSuffix("\n").split("\n")
            val sorted = if (file.name.endsWith(".puml")) sortConsecutiveLines(lines) { it.startsWith("Rel(") } else lines
            val normalized = sorted.joinToString("\n") + "\n"
            if (normalized != text) {
                file.writeText(normalized)
            }
        }
    }
}

tasks.register<JavaExec>("architectureDocs") {
    description = "モジュールの図を生成し、PlantUML で SVG に変換する（外部の描画サーバーは使わない）。"
    group = "documentation"
    dependsOn(generateArchitectureDocs)
    classpath = plantuml
    mainClass = "net.sourceforge.plantuml.Run"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    // SANDBOX: ファイルや URL の読み込みを禁じ、同梱の標準ライブラリ（C4 を含む）だけを使う
    systemProperty("PLANTUML_SECURITY_PROFILE", "SANDBOX")
    systemProperty("java.awt.headless", "true")
    val outputDir = architectureDocsDir.asFile
    argumentProviders.add(
        CommandLineArgumentProvider {
            // smetana: Graphviz を使わない配置エンジン。Graphviz の有無や版で図が変わらないようにする
            listOf(
                "--svg",
                "--charset",
                "UTF-8",
                "--pragma",
                "layout=smetana",
                "--disable-metadata",
                "--stop-on-error",
                "--no-error-image",
            ) +
                outputDir.listFiles { file -> file.name.endsWith(".puml") }!!.sorted().map { it.absolutePath }
        },
    )
}

tasks.register<Test>("generateGlossaryDocs") {
    description = "用語集の正本（docs/glossary/*.yaml）から、人が読む Markdown（コンテキストごとと索引）を docs/glossary/ に書き出す。"
    group = "documentation"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags(glossaryDocsTag)
    }
    // 毎回生成し直す（正本の変化を文書に必ず反映する）
    outputs.upToDateWhen { false }
}

// ---- E2E テスト（ADR-0017）----
// ./gradlew e2eTest で実行する。check と build には含めない。前提は Docker（Testcontainers）と Playwright の Chromium
val playwrightInstall = tasks.register<JavaExec>("playwrightInstall") {
    description = "Playwright の CLI で、E2E テストに使うブラウザ（Chromium）を取得する。取得済みなら何もしない。"
    group = "verification"
    classpath = e2eTest.runtimeClasspath
    mainClass = "com.microsoft.playwright.CLI"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    args("install", "chromium")
}

tasks.register<Test>("e2eTest") {
    description = "Playwright for Java の E2E テストを、ヘッドレスの Chromium で実行する。"
    group = "verification"
    testClassesDirs = e2eTest.output.classesDirs
    classpath = e2eTest.runtimeClasspath
    dependsOn(playwrightInstall)
    shouldRunAfter(tasks.test)
    // ブラウザの取得は playwrightInstall だけで行い、テストの中では取得しない
    environment("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1")
}

// E2E テストは build で実行しないが、ソースのコンパイルの誤りは build の時点で見つける
tasks.check { dependsOn(e2eTest.classesTaskName) }
