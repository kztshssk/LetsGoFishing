# 技術設計書: ubiquitous-language

## 概要

**目的**: 業務の概念ごとに、日本語の用語・英語名・定義を 1 か所で決めた用語集（ユビキタス言語）を持ち、開発者と AI エージェントが名前を推測せずに spec とコードを書けるようにする。

**利用者**: spec を作り実装する開発者と AI エージェントが、requirements で日本語の語を、design で英語名を決めるときに使う。人は生成された Markdown を読み、AI は YAML の正本を読む。

**影響**: 新しく `docs/glossary/`（正本・スキーマ・生成した文書）、`.kiro/steering/naming.md`、用語集の検査のテストを足す。既存のコードは、名前の揺れの解消のための改名だけを行い、振る舞いは変えない（要件 5.5）。

### 目標
- core・spots・conditions の業務の概念を英語名まで、comparison を日本語と定義だけ、用語集に載せる
- 用語集の形式の誤り、生成した文書のずれ、用語集とコードの食い違い、DB の識別子の形式の誤りを、既存のテストと同じ手順で検出する
- 命名の規約を、spec と実装の作業で毎回読まれる steering にする
- marine-conditions で見つかった名前の揺れを解消する

### 対象外
- spot-comparison の英語名の決定と実装（spot-comparison の design で行う）
- 技術の用語、画面の表示文言（`messages.properties`）とそのキー
- cc-sdd のスキルの書き換え
- 名前以外のコードの整理（例: `ZoneId.of("Asia/Tokyo")` の重複）

## 境界の約束

### この spec が持つもの
- **用語集**: `docs/glossary/` の正本（コンテキストごとの YAML）、スキーマ（`schema.json`）、生成した Markdown（コンテキストごとと索引）
- **命名の規約**: `.kiro/steering/naming.md`（訳し方、改名の規則、DB の命名規則、用語集の使い方）と、CLAUDE.md の既定の steering への登録
- **用語集の検査**: `src/test/java/com/letsgofishing/glossary/` のテストと、生成のための Gradle タスク `generateGlossaryDocs`
- **判断の記録**: ADR-0019
- **改名**: 下の「改名の一覧」に挙げた名前の変更と、マイグレーション V4（列名と制約名の変更）

### 対象外
- `conditions::query`・`spots::query` の公開 API の形（今回の改名は公開 API を変えない）
- 改名に伴わない振る舞いの変更
- `ConditionsDataFormatDocumentTest` の役割（形式の文書が公開 API を網羅するか）。用語集の検査とは別に残す
- 構成図の生成（`generateArchitectureDocs`）

### 許可する依存
- 用語集の検査（テストのコードだけ）→ `tools.jackson.dataformat:jackson-dataformat-yaml`（Spring Boot の BOM が管理する 3.1.8）、`com.networknt:json-schema-validator:3.0.9`、ArchUnit（既存）、Testcontainers と Flyway（既存）、JUnit・AssertJ（既存）
- アプリのコード（`src/main`）は用語集に依存しない。用語集はテストと文書と AI だけが読む
- 用語集の検査 → アプリのクラスファイル、`src/main/java` のソースの文字列リテラル、`application*.yml`、Flyway を適用した DB のカタログ（読み取りだけ）

### 再検証が必要になる変更
- `schema.json` の項目や「公開の範囲」の値を変えるとき — すべてのコンテキストの YAML と生成した文書
- `naming.md` の改名の規則を変えるとき — 以後の spec の改名の進め方
- 設定キー `letsgofishing.conditions.tide-not-published-ttl` の名前 — deployment（本番の環境変数。今は既定値だけで、環境変数は設定していない）
- 列名の変更（V4）— deployment（ADR-0016 の後方互換のマイグレーション。リリース前なので 1 回で行う）
- comparison の英語名を決めるとき — spot-comparison の design で `comparison.yaml` を更新する

## アーキテクチャ

### 既存のアーキテクチャとの関係
- 文書とコードの照合は、既存の `ConditionsDataFormatDocumentTest`（ArchUnit で公開 API を集める）と `TidePhaseTableTest`（文書の表を読む）と同じ型で作る
- 生成は、既存の `generateArchitectureDocs` と同じく「タグを付けたテストを、専用の Test 型のタスクで動かす」形にする。違いは、生成物と commit 済みの内容のずれを、通常の `test` で検出すること
- 用語集の検査はアプリのモジュール（core・spots・conditions）に属さない。テストのパッケージ `com.letsgofishing.glossary` に置く（`ModularityTest`・`HexagonalArchitectureTest` は本番のクラスだけを対象にするので影響しない）

### 構成

```mermaid
graph TB
    subgraph docs_glossary
        Schema[schema.json]
        Yaml[context yaml files]
        Md[generated markdown]
    end
    subgraph test_glossary
        Loader[GlossaryLoader]
        Renderer[GlossaryMarkdownRenderer]
        Model[Glossary model]
        SchemaTest[GlossaryFormatTest]
        UpToDate[GlossaryDocumentsUpToDateTest]
        CodeTest[GlossaryCodeConsistencyTest]
        DbTest[GlossaryDatabaseConsistencyTest]
        Generator[GlossaryDocumentationTest]
        Tokens[IdentifierTokens]
    end
    App[application classes and sources]
    Config[application yml]
    Db[(migrated test DB)]
    Steering[steering naming md]

    Loader --> Yaml
    Loader --> Schema
    Loader --> Model
    Renderer --> Model
    SchemaTest --> Loader
    UpToDate --> Renderer
    UpToDate --> Md
    Generator --> Renderer
    Generator --> Md
    CodeTest --> Loader
    CodeTest --> Tokens
    CodeTest --> App
    CodeTest --> Config
    DbTest --> Loader
    DbTest --> Tokens
    DbTest --> Db
    Steering -.-> Yaml
```

- **依存の向き**: 正本（YAML とスキーマ）← 読み込み（`GlossaryLoader`）← 生成と検査。アプリのコードは用語集を知らない
- **正本は 1 つ**: 人が読む Markdown は必ず正本から生成し、手で直さない（要件 2.1）

### 技術スタック

| 層 | 採用するもの / 版 | 役割 | 備考 |
|---|---|---|---|
| 正本 | YAML（YAML 1.2 として読む） | 用語集のコンテキストごとのファイル | 英語名は引用符で囲む |
| 読み込み | `jackson-dataformat-yaml` 3.1.8（Spring Boot の BOM が管理） | YAML を `JsonNode` と record に読む | snakeyaml-engine で YAML 1.2 として読むので `NO`・`ON` が真偽値にならない。重複したキーは `STRICT_DUPLICATE_DETECTION` で誤りにする |
| スキーマの検査 | `json-schema-validator`（networknt）3.0.9、JSON Schema 2020-12 | 必須の項目と値の検査 | Jackson 3.1.8 にそのまま対応。誤りの位置を JSON Pointer（例: `/terms/3/exposure`）で示せる |
| コードの走査 | ArchUnit 1.4.2（既存） | 本番のクラス名・項目・メソッド・列挙値を集める | |
| DB のカタログ | Testcontainers の PostgreSQL と Flyway（既存） | V1〜V4 を適用した後のテーブル・列・制約・CHECK の値を読む | 適用済みのマイグレーションを書き換えずに、今のスキーマで照合するため |
| 生成 | Gradle の Test 型のタスク `generateGlossaryDocs` | Markdown を書き出す | `generateArchitectureDocs` と同じ型 |

いずれもテストの依存（`testImplementation`）だけに足す。選定の経緯は `research.md` を参照。

## ファイル構成の計画

### ディレクトリ構成
```
docs/glossary/
├── schema.json                 # 正本の JSON Schema（2020-12）
├── core.yaml                   # 正本: core の用語
├── spots.yaml                  # 正本: spots の用語
├── conditions.yaml             # 正本: conditions の用語
├── comparison.yaml             # 正本: comparison の用語（日本語と定義だけ。英語名は null）
├── README.md                   # 生成: 索引（コンテキストと spec の対応、各ファイルへのリンク、使い方）
├── core.md                     # 生成: core の用語の表
├── spots.md                    # 生成
├── conditions.md               # 生成
└── comparison.md               # 生成

.kiro/steering/naming.md        # 命名の規約（AI が毎回読む）

docs/adr/0019-ubiquitous-language-glossary.md  # 判断の記録

src/test/java/com/letsgofishing/glossary/
├── Glossary.java                       # 用語集のモデル（record: GlossaryFile、Term、CodeLocation、AvoidedWord、Exposure）
├── GlossaryLoader.java                 # YAML を読み、スキーマで検査し、モデルにする
├── GlossaryMarkdownRenderer.java       # モデルから Markdown の文字列を作る（純粋な関数）
├── IdentifierTokens.java               # 識別子を単語に分ける（camelCase・kebab-case・snake_case）
├── GlossaryFormatTest.java             # 要件 1.2〜1.4、1.7、2.2: スキーマ、コンテキストの中の重複
├── GlossaryDocumentsUpToDateTest.java  # 要件 2.3: 生成結果と commit 済みの Markdown の一致
├── GlossaryDocumentationTest.java      # タグ glossary-docs: Markdown を書き出す（通常の test では動かない）
├── GlossaryCodeConsistencyTest.java    # 要件 3.1、3.2、3.4: Java・設定キー・ログ・エラーコードとの照合
└── GlossaryDatabaseConsistencyTest.java # 要件 3.1〜3.3: DB の列・値との照合、使わない語、識別子の形式（Testcontainers）

src/main/resources/db/migration/V4__rename_conditions_columns.sql  # 列名と制約名の変更（改名の一覧の R15、R16）
```

### 変更するファイル
- `build.gradle.kts` — テストの依存 2 つを足す。`tasks.test` にタグ `glossary-docs` の除外と、`docs/glossary` を入力に足す（用語集だけを変えても検査が流れるように）。`generateGlossaryDocs` タスクを足す
- `CLAUDE.md` — 「既定のファイル」に `naming.md` を足す
- `docs/README.md` — 構成の表に `glossary/` を足す
- `docs/adr/README.md` — 一覧に ADR-0019 を足す
- 改名の対象のファイル（下の「改名の一覧」）

## システムの流れ

### 用語集の検査と生成

```mermaid
flowchart TB
    Edit[YAML を編集] --> Test[gradlew test]
    Test --> Format{スキーマと重複の検査}
    Format -->|誤り| Fail1[用語と項目を示して失敗]
    Format -->|通る| Up{生成結果と commit 済みの Markdown が一致}
    Up -->|不一致| Fail2[generateGlossaryDocs の実行を促して失敗]
    Up -->|一致| Code{英語名がコードと DB に実在し 使わない語が現れない}
    Code -->|食い違い| Fail3[用語と場所を示して失敗]
    Code -->|一致| Pass[成功]
    Fail2 --> Gen[gradlew generateGlossaryDocs]
    Gen --> Commit[YAML と Markdown を一緒に commit]
```

- 3 つの検査は独立したテストクラスで、1 つでも失敗すればビルド全体が失敗する（要件 3.5）
- 生成は手で `generateGlossaryDocs` を実行して行い、通常の `test` はファイルを書き換えない

### 用語の追加・変更（cc-sdd のフェーズとの対応）

```mermaid
flowchart LR
    Req[requirements] -->|新しい業務の語| AddJa[日本語と定義を YAML に足す]
    Design[design] -->|英語名と場所を決める| AddEn[英語名・コード上の場所・公開の範囲を足す]
    Impl[実装] -->|コードを書く| Check[用語集の検査が通る]
    Rename[既存の名前を変える] -->|naming.md の改名の規則| Decide[通常の変更か spec か]
```

- 用語集の変更は、そのフェーズの成果物と一緒に人の承認を受ける（要件 6.4）

## 要件のトレーサビリティ

| 要件 | 概要 | コンポーネント | 仕組み |
|---|---|---|---|
| 1.1 | コンテキストごとに分ける | `docs/glossary/*.yaml`、`Glossary.GlossaryFile.context` | ファイルの分け方 |
| 1.2 | 7 項目 | `schema.json`、`Glossary.Term` | スキーマの必須の項目 |
| 1.3 | 日本語が正、1 対 1 | `GlossaryFormatTest` | コンテキストの中で `ja` と `en` の重複を検査 |
| 1.4 | 公開の範囲 | `schema.json` の `exposure` の列挙 | スキーマ |
| 1.5 | 業務の概念だけ | `naming.md`、design・実装のレビュー | 人のレビュー（機械では判定しない） |
| 1.6 | 初版の範囲 | `core.yaml`、`spots.yaml`、`conditions.yaml` | 下の「初版の内容」 |
| 1.7 | comparison は日本語と定義だけ | `comparison.yaml`（`en: null`）、`GlossaryMarkdownRenderer` | 「未定」と表示 |
| 1.8 | 同じ日本語を別のコンテキストで別定義 | コンテキストごとのファイル | 重複の検査はファイルの中だけ |
| 1.9 | spec とコンテキストの対応 | YAML の `specs`、生成した `README.md` | 索引に表を出す |
| 2.1 | 正本 1 つ、文書は生成 | `GlossaryLoader`、`GlossaryMarkdownRenderer`、`GlossaryDocumentationTest` | 生成の流れ |
| 2.2 | 必須の項目・値の誤りを示す | `GlossaryLoader`、`GlossaryFormatTest` | スキーマの誤りの位置を用語の `ja` に読み替えて示す |
| 2.3 | 文書のずれを示す | `GlossaryDocumentsUpToDateTest` | 生成結果との比較 |
| 2.4 | 文書をリポジトリに含める | `docs/glossary/*.md`、`README.md` | commit |
| 3.1 | 英語名がコードにない | `GlossaryFormatTest`（英語名との対応）、`GlossaryCodeConsistencyTest`・`GlossaryDatabaseConsistencyTest`（場所の実在） | 場所の文字列と、コード・DB |
| 3.2 | 使わない語が識別子に現れる | 同上、`IdentifierTokens` | 単語の列で照合 |
| 3.3 | DB の識別子の形式 | `GlossaryDatabaseConsistencyTest` | 適用後のカタログの名前を正規表現で検査 |
| 3.4 | 英語名が未定なら照合しない | 同上 | `en == null` を除く |
| 3.5 | 既存のテストと同じ手順 | `build.gradle.kts` の `tasks.test` | `./gradlew test` に含める |
| 4.1 | 訳し方の規則 | `naming.md` | 「訳し方」の節 |
| 4.2 | 改名の進め方（3 段階 × リリースの前後） | `naming.md` | 「改名の規則」の表 |
| 4.3 | リリース後の外部契約は変えない | `naming.md` | 同上 |
| 4.4 | DB の命名規則 | `naming.md`、`GlossaryDatabaseConsistencyTest` | 規則と形式の検査 |
| 4.5 | 正本の場所を示す | `naming.md` | 「用語集」の節 |
| 4.6 | 毎回読み込む | `CLAUDE.md` の既定の steering | 登録 |
| 4.7 | 規約は簡潔、一覧は用語集 | `naming.md`（100 行程度） | 一覧を持たない |
| 5.1 | 揺れをそろえる | 改名の一覧、用語集の定義 | 下の「改名の一覧」 |
| 5.2 | 必ず直す 3 件 | R1（控える期間）、R2（ソース名）、R3（古い予報での代用） | 同上 |
| 5.3 | 公開 API・設定キー・ログ・DB まで | 改名の一覧の「範囲」 | 同上 |
| 5.4 | 適用済みのマイグレーションを書き換えない | `V4__rename_conditions_columns.sql` | 新しいマイグレーション |
| 5.5 | 振る舞いを変えない | 既存のすべてのテスト | 改名の前後で全件成功 |
| 5.6 | 文書をそろえる | 改名の一覧の「文書」 | 同上 |
| 5.7 | 元の名前を使わない語に | 各 YAML の `avoid` | 同上 |
| 5.8 | 変えられない名前は旧名に | 各 YAML の `legacyNames` | conditions の `INVALID_PERIOD`・`conditions.invalid-period`（公開 API の値として残す。naming.md の Period の規則） |
| 6.1 | requirements で日本語 | `naming.md` の「用語集の育て方」 | 手順 |
| 6.2 | design で英語名 | 同上 | 手順 |
| 6.3 | 改名は規則に従う | 同上、「改名の規則」 | 手順 |
| 6.4 | 承認の対象に含める | 同上 | 用語集の差分をフェーズの成果物と一緒に出す |

## コンポーネントとインターフェース

### 用語集の正本

#### YAML の形

```yaml
# docs/glossary/conditions.yaml
context: conditions                # コンテキストの id（ファイル名と同じ）
title: 海の条件                     # 表示名
module: com.letsgofishing.conditions # コードのモジュール。comparison は null
specs: [marine-conditions]         # この語を持つ spec
scope:                             # 使わない語を照合する既定の範囲（comparison は空）
  packages: [com.letsgofishing.conditions]
  configPrefixes: [letsgofishing.conditions]
  tables: [forecast_cache, tide_table_cache, tide_station]
terms:
  - ja: 掲載なしの再確認を控える長さ
    en: "tideNotPublishedTtl"
    definition: 潮位表が掲載されていなかった地点・年を、もう一度問い合わせるまで待つ長さ。既定 24 時間
    kind: duration                 # 期間 / 期限 / それ以外（下の表）
    exposure: operational          # internal / operational / external-contract
    code:
      - "config:letsgofishing.conditions.tide-not-published-ttl"
      - "java:com.letsgofishing.conditions.config.ConditionsProperties#tideNotPublishedTtl"
    avoid:
      - word: "not found"
        note: 潮位表が「無い」のではなく「掲載されていない」。404 の意味に引きずられない
    legacyNames: []
```

| 項目 | 必須 | 内容 |
|---|---|---|
| `ja` | ○ | 日本語の用語（正）。具体的に書く |
| `en` | ○（null 可） | 英語名。comparison のように未定なら `null` |
| `definition` | ○ | 定義。期間なら長さ、期限なら何の境目の時刻かを書く |
| `kind` | ○ | `duration`（期間）、`instant`（期限・時刻）、`concept`（それ以外） |
| `exposure` | ○ | `internal`（内部）、`operational`（運用）、`external-contract`（外部契約） |
| `code` | ○（空可） | コード上の場所の一覧（下の書式）。`en` が null なら空 |
| `avoid` | ○（空可） | 使わない語。`word`、`note`（理由）、任意で `scope`（下）と `match`（`tokens` か `exact`、既定は `tokens`）と `target`（照合する識別子の種類を絞る。`log-key` ならログのキーとだけ照合する。省けばすべての種類） |
| `legacyNames` | ○（空可） | 変えられない旧名。`name` と `where`（例: DB の列） |

ファイルの先頭には `context`・`title`・`module`・`specs`・`scope`（`packages`・`configPrefixes`・`tables`）を置く。`scope` は使わない語を照合する既定の範囲で、コンテキストとコード・テーブルの対応を機械的に決める（推測させない）。

**コード上の場所の書式**（`種類:名前`）

| 種類 | 例 | 検査のしかた |
|---|---|---|
| `java` | `java:com.letsgofishing.conditions.SourceStatus#stale` | クラス（`#` なし）か、項目・record の要素・メソッド・列挙値（`#` 以降）が本番のクラスにある |
| `config` | `config:letsgofishing.conditions.failure-backoff` | `application.yml` を平らにしたキーにある |
| `db` | `db:forecast_cache.retry_not_before` | 適用後の DB にテーブル（`.` なし）か列がある |
| `db-value` | `db-value:tide_table_cache.status=NOT_PUBLISHED` | その列の CHECK 制約の定義に値がある |
| `log` | `log:jma-tide-table` | `src/main/java` の文字列リテラルにある |
| `error` | `error:conditions.out-of-window` | `src/main/java` の文字列リテラルにある |
| `log-key` | `log-key:via` | `src/main/java` の文字列リテラルの中に `via=` の形（英字で始まる語の直後に `=`）で現れる。ログの 1 行に並ぶ `キー=値` のキー。キーはリテラルの先頭か空白の直後から始まるものだけを集め（`(?<!\S)[A-Za-z][A-Za-z0-9_]*=`、`==` は除く）、URL の問い合わせの引数（`?notice=`）は集めない |

- **英語名との対応**: すべての場所が実在することに加え、場所のうち少なくとも 1 つが英語名の単語の列を連続して含むことを確かめる。照合する名前は、`java` なら型の単純名と項目名をつないだもの（`TideStation#code` → tide, station, code）、`config` ならキー全体、`db` ならテーブル名と列名、`db-value`・`log`・`error` なら値そのもの、`log-key` ならキーそのもの。これにより、型の中で型名を繰り返さない書き方（`TideStation.code`）や、conditions の中の略（`station_code`）も、英語名どおりの代表の場所が 1 つあれば許される
- **使わない語の照合のしかた**: `match: tokens`（既定）は、識別子を単語に分けて単語の列が連続して含まれれば当たる。`match: exact` は、識別子（クラス名・項目名・設定キー・列名・文字列リテラル全体・文字列リテラルの中のログのキー）が語と完全に一致したときだけ当たる。新しい名前に元の名前の単語の列が含まれる場合（`jma-tide` と `jma-tide-table`、`bearingDeg` と `seawardBearingDeg`）や、一般語の元の名前（`from`、`reason` など）は `exact` で記録する（要件 5.7 を誤検出なしで満たすため）
- **使わない語の範囲**: 既定はファイルの `scope`（`packages` の下の本番のクラスとそのソースの文字列リテラル、`configPrefixes` で始まる設定キー、`tables` のテーブル名と列名）。使わない語に `scope: all` を付けると全体を対象にする。一般語（`stale`、`source` など）は使わない語にしない。元の名前が、ほかの種類の識別子では正当な名前として残る場合（ログのキーの `station`・`code` と、Java の要素の `station`・`code`）は、`target` で照合する種類を絞る

#### スキーマ（`schema.json`）
- JSON Schema 2020-12。上の表の必須・型・列挙を定める。`$id` を付けてレジストリに登録する
- `exposure`・`kind` は列挙、`code` の各要素は `^(java|config|db|db-value|log|log-key|error):.+$`、`en` は `^[A-Za-z][A-Za-z0-9_-]*$` か null（英字で始まる。Java の名前・列挙値・ログ名の書き方のまま書き、設定キーや列名との対応は `code` の側で表す）
- ファイルの中の重複（`ja`・`en`）はスキーマでは表せないので、`GlossaryFormatTest` で検査する

### 用語集の検査（テスト）

#### Glossary（モデル）

```java
package com.letsgofishing.glossary;

record GlossaryFile(String context, String title, @Nullable String module, List<String> specs,
                    Scope scope, List<Term> terms) {}

/** 使わない語を照合する既定の範囲。comparison は空。 */
record Scope(List<String> packages, List<String> configPrefixes, List<String> tables) {}

record Term(String ja, @Nullable String en, String definition, TermKind kind, Exposure exposure,
            List<CodeLocation> code, List<AvoidedWord> avoid, List<LegacyName> legacyNames) {}

enum TermKind { DURATION, INSTANT, CONCEPT }
enum Exposure { INTERNAL, OPERATIONAL, EXTERNAL_CONTRACT }   // YAML では internal / operational / external-contract

sealed interface CodeLocation {
    record JavaMember(String className, @Nullable String member) implements CodeLocation {}
    record ConfigKey(String key) implements CodeLocation {}
    record DbObject(String table, @Nullable String column) implements CodeLocation {}
    record DbValue(String table, String column, String value) implements CodeLocation {}
    record LogSource(String name) implements CodeLocation {}
    record LogKey(String key) implements CodeLocation {}
    record ErrorCode(String code) implements CodeLocation {}
}

record AvoidedWord(String word, String note, AvoidScope scope, AvoidMatch match, AvoidTarget target) {}
enum AvoidScope { CONTEXT, ALL }
enum AvoidMatch { TOKENS, EXACT }
enum AvoidTarget { ANY, LOG_KEY }
record LegacyName(String name, String where) {}
```

#### GlossaryLoader

| 項目 | 内容 |
|---|---|
| 役割 | `docs/glossary/*.yaml` を読み、スキーマで検査し、`GlossaryFile` の一覧にする |
| 要件 | 1.1、1.2、1.4、2.1、2.2 |

- `static List<GlossaryFile> loadAll(Path dir)`: `schema.json` と各 YAML を読む。スキーマの誤りがあれば、ファイル名・用語の `ja`（JSON Pointer の `/terms/{i}` から読み替え）・項目を並べた `AssertionError` にする
- YAML は `YAMLMapper`（`StreamReadFeature.STRICT_DUPLICATE_DETECTION` を有効）で `JsonNode` に読み、スキーマで検査してから record にする

#### GlossaryMarkdownRenderer

| 項目 | 内容 |
|---|---|
| 役割 | モデルから Markdown の文字列を作る。決定的（同じ入力から同じ出力） |
| 要件 | 1.7、1.9、2.1、2.4 |

- `static String renderContext(GlossaryFile file)`: 見出し、対応する spec、用語の表（日本語・英語名・種類・定義・公開の範囲・コード上の場所・使わない語・旧名）。用語は YAML に書いた順（人が意味のまとまりで並べる）に出す
- `static String renderIndex(List<GlossaryFile> files)`: コンテキストと spec と module の対応の表、各ファイルへのリンク、「この文書は生成物。正本は YAML、生成は `./gradlew generateGlossaryDocs`」の注記
- 英語名が `null` の用語は、モジュールを持たないコンテキスト（comparison）では「未定（spot-comparison の design で決める）」と出し（1.7）、モジュールを持つコンテキストでは「なし（コードに名前を持たない）」と出す
- 改行は `\n`、末尾の改行は 1 つ。生成日時は入れない

#### GlossaryFormatTest
- 要件 1.2〜1.4、1.7、2.2、3.1。`GlossaryLoader.loadAll` が誤りなく読めること、各ファイルの中で `ja` と `en`（null を除く）が重複しないこと、`module` が null のファイル（comparison）では全用語の `en` が null で `code` が空であることを確かめる
- 英語名との対応（場所のどれか 1 つが英語名の単語の列を含む）もここで判定する。場所の文字列だけで決まり、コードや DB を読まなくてよいので、照合のテスト（実在の確認）と持ち主を分ける

#### GlossaryDocumentsUpToDateTest と GlossaryDocumentationTest
- 要件 2.3、2.4。`UpToDateTest` は各ファイルについて `renderContext`・`renderIndex` の結果と commit 済みの Markdown を（`\r\n` を `\n` に直して）比べ、違えば「`./gradlew generateGlossaryDocs` を実行して commit してください」と示して失敗する
- `GlossaryDocumentationTest` は `@Tag("glossary-docs")` を付け、同じ結果を `docs/glossary/` に UTF-8 で書く。通常の `test` からは除外する

#### IdentifierTokens
- 要件 3.1、3.2。`static List<String> split(String identifier)`: 大文字の境目、`-`・`_`・`.`・空白で分け、小文字にする（例: `isFresh` → `is, fresh`、`retry_not_before` → `retry, not, before`）。`containsSequence(List<String> haystack, List<String> needle)` で単語の列が連続して含まれるかを判定する（部分文字列では照合しない）

#### GlossaryCodeConsistencyTest
- 要件 3.1、3.2、3.4。DB 以外を扱い、Spring を起動しない
- 照合の材料: ArchUnit で `com.letsgofishing` の本番のクラス（クラス名、項目、メソッド、列挙値）、`application.yml` を平らにした設定キー、`src/main/java` の文字列リテラル（ログのソース名とエラーコードの照合のため）
- `java`・`config`・`log`・`log-key`・`error` の場所が実在することを確かめる（3.1）。ログのキーは、文字列リテラルの中の `英字で始まる語=` から集める（2026-12-19 追加）。英語名との対応は `GlossaryFormatTest` が判定する。`en` が null の用語は除く（3.4）
- 使わない語: ファイルの `scope` の `packages`・`configPrefixes` の範囲（`scope: all` なら全体）の識別子（クラス名・項目・メソッド・列挙値・設定キー・文字列リテラルの中の英字の語・ログのキー）を単語に分け、使わない語の単語の列が現れたら、語と場所を示して失敗する（3.2）。テストのコードとコメントは対象にしない

#### GlossaryDatabaseConsistencyTest
- 要件 3.1〜3.4。`TestcontainersConfiguration` で PostgreSQL を起動し、Flyway で V1〜V4 を適用した後のカタログを読む（テーブルと列は `information_schema.tables`・`columns`、制約は `pg_constraint`、CHECK 制約の定義は `pg_get_constraintdef`）。制約名を `information_schema.table_constraints` から読まないのは、PostgreSQL 17 では NOT NULL が内部の自動の名前（`2200_16398_1_not_null` など）で入り、マイグレーションで付けた名前でないのに形式の検査に落ちるため
- `db`・`db-value` の場所の実在（3.1）、使わない語がファイルの `scope` の `tables`（`scope: all` なら全テーブル）のテーブル名・列名に現れないこと（3.2）
- テーブル名・列名・制約名がすべて `^[a-z][a-z0-9_]*$` に合うこと（3.3）。`flyway_schema_history` も対象に含める（合っている）
- 適用済みのマイグレーションの古い名前（例: V2 の `lat_key`）は、今のカタログには現れないので誤検出しない

### 命名の規約（`.kiro/steering/naming.md`）

| 節 | 内容 | 要件 |
|---|---|---|
| 用語集 | 正本は `docs/glossary/<コンテキスト>.yaml`。名前を付ける前に、そのコンテキストの YAML を読む。英語名・使わない語・公開の範囲は YAML を正とする | 4.5 |
| 訳し方 | 日本語が正。業界で定着した英語（TTL、stale、backoff、window、timeout など）や外部の API の名前がある概念は、その英語を使い、日本語はその意味を具体的に書く。英語を日本語から訳し直さない。期間と期限を区別し、期限の英語は何の境目かで選ぶ（失効 = `expiresAt`、禁止の終わり = `notBefore`）。新しく付ける期間（長さ）の名前に `Period` は使わない（`java.time.Period` と紛らわしい。波の周期は対象外）。単位の接尾辞（`Ms` は m/s だけ、ミリ秒は `Millis`、`Cm`、`Deg`、`M`、`Mm`、`S`、`Km`）。略語は定着したもの（`id`、`url` など）だけ。型の中では型名を繰り返さない（`TideStation.code`）。`Min`/`Max` は最小・最大だけに使う。ログのソース名は外部の API の名前 | 4.1 |
| 改名の規則 | 依存している相手の 3 段階（コードの内部／自分たちの運用／外部の契約）× リリースの前後の表（下） | 4.2、4.3 |
| DB の命名規則 | テーブルは単数形の snake_case。列はコード上の項目名の snake_case（単位の接尾辞も同じ）。識別子は `^[a-z][a-z0-9_]*$`。主キーの制約名は `<テーブル>_pkey`、そのほかは `<テーブル>_<列>_<種類>`（`key`、`check`） | 4.4 |
| 用語集の育て方 | requirements で日本語と定義を足す、design で英語名・場所・公開の範囲を足す、改名は改名の規則に従う、用語集の差分はそのフェーズの承認に含める | 6.1〜6.4 |

**改名の規則の表**

| 依存している相手 | 例 | リリース前 | リリース後 |
|---|---|---|---|
| コードの内部 | domain・application の型、private の名前 | 通常の変更 | 通常の変更 |
| 自分たちの運用 | モジュール間の公開 API、DB の列・値、設定キー、自分たちのログや監視、手順書 | spec として直す | spec として直す（DB は ADR-0016 の順に、リリースを分けて、監視の検索条件と手順書も同時に） |
| 外部の契約 | 外部に公開した URL・API、外部連携の項目、利用者のブックマーク | spec として直す | 原則として変えない。旧名に記録し境界で変換する。変えるなら ADR を書き、版を分けて非推奨の期間を設ける |

`naming.md` は 100 行程度に保ち、用語の一覧は持たない（4.7）。CLAUDE.md の「既定のファイル」に足して毎回読み込ませる（4.6）。cc-sdd のスキルの「Core steering context」の記述は変えない。

## 改名の一覧（要件 5）

承認済みの方針（業界で定着した英語は保ち、日本語を具体化する。期間と期限を区別する）で仕分けた結果。番号は research.md の揺れの候補の番号（R24〜R27 は初版を作る過程で見つけたもので、research.md にはない）。

| R | 用語（日本語） | 変更 | 範囲 | 主なファイル |
|---|---|---|---|---|
| R1 | 再取得を控える長さ（期間）/ 再取得を控える終わりの時刻（期限）/ 再取得を控えている（状態） | コードは変えない。用語集で 3 つを別の用語として定義する（`failureBackoff`、`retryNotBefore`、`BACKING_OFF`） | — | `conditions.yaml` |
| R2 | 気象庁の潮位表（取得元のログ名） | `jma-tide` → `jma-tide-table` | ログ | `JmaTideTableClient`、`JmaTideTableClientTest`、見本のファイル名 `jma-tide-MR-2026.txt` → `jma-tide-table-MR-2026.txt` と参照箇所、`src/test/resources/conditions/README.md` |
| R3 | 失効した予報での代用（`stale`） | 定義を一本化: 予報を取り直せず、保存していた予報を使ったとき（再利用の寿命の内でも）。コードは変えない | 公開 API の Javadoc、文書 | `SourceStatus` の Javadoc、`docs/architecture/conditions-data-format.md`、marine-conditions の design.md |
| R4 | 予報の失効時刻（期限、計算で求める） | 内部の `isFresh` → `isBeforeExpiry`（失効時刻と比べる名前に） | 内部 | `CachedForecastSource` |
| R6 | 掲載なしの再確認を控える長さ（期間） | `tide-not-found-ttl` → `tide-not-published-ttl`、`tideNotFoundTtl` → `tideNotPublishedTtl`。文書の「存在しない」→「掲載なし」 | 設定キー、内部 | `application.yml`、`ConditionsProperties`、`ConditionsSettings`、`TideTableSource`、関係するテスト、marine-conditions の requirements 7.5・design、`conditions-data-format.md` |
| R12 | 潮位表の取得の経路（ログのキー。保存していた潮位表か、取り直したものか） | ログのキー `origin=` → `via=`（値は `cached`・`fetched`）。同じ行の `source=` はソース名なので変えない。`parse` の引数名も `via` にする | ログ | `TideTableSource` |
| R13 | 取得元の問題 | `FetchResult.Failed.reason` と `TideTableSource` の内部の結果の `reason` → `problem`、ログのキー `reason=` → `problem=` | 内部、ログ | `FetchResult`、`ExternalCall`、`ExternalFailures`、各クライアント、`CachedForecastSource`、`TideTableSource`、テスト、`error-handling.md` |
| R15 | 同じ地点とみなす座標のキー | 列 `lat_key`・`lon_key` → `latitude_key`・`longitude_key` | DB の列 | `V4`、`ForecastCacheJpaEntity`、`ForecastCacheJpaRepository` の SQL、テスト、`data-model.md`、marine-conditions の design.md |
| R16 | 緯度・経度の度の部分と分の部分 | 列 `latitude_deg`・`latitude_min`・`longitude_deg`・`longitude_min` → `latitude_degrees`・`latitude_minutes`・`longitude_degrees`・`longitude_minutes`。CHECK 制約の名前も列名に合わせて変える。エンティティの項目名も同じ | DB の列と制約、内部 | `V4`、`TideStationJpaEntity`、`TideStationAdapter`、`ConditionsMigrationTest`、`docs/operations/tide-stations.md` の SQL、`data-model.md`、marine-conditions の design.md |
| R17 | 海側の方位（地図に渡す JSON） | `SpotMapMarker.bearingDeg` → `seawardBearingDeg` | 内部（画面の JSON） | `SpotMapMarker`、`static/js/spots/spot-list-map.js`、関係するテスト |
| R20 | 要求の期間の初日・最終日 | 内部の引数 `from`・`to` → `startDate`・`endDate`。ただし `ForecastWindow.covers` は、予報の取得期間（`ForecastWindow` 自身の `startDate`・`endDate()`）と区別するため `requestedStartDate`・`requestedEndDate` にする | 内部 | `CachedForecastSource.get`、`TideTableSource.get`、`ForecastWindow.covers`、`MarineConditionsService` |
| R24 | 釣り場の編集（編集画面の入力で、識別子以外の項目をすべて置き換え、業務ルールを検査し直す） | ユースケースの `update` → `revise`（ドメインの `Spot#revise` にそろえる）。画面の URL `/spots/{id}/edit` と文言のキーの `edit` は「編集画面」の名前なので変えない | 内部 | `ManageSpotsUseCase`、`ManageSpotsService`、`SpotFormController`、テスト、spot-registry の design.md |
| R25 | HTTP の状態コード（外部の取得のログ） | ExternalCall のログのキー `status=` → `httpStatus=`。`status=` は潮位表の記録の状態（`FOUND`・`NOT_PUBLISHED`・`FAILED`）だけに使う | ログ | `ExternalCall`、各クライアントのテスト |
| R26 | 潮位観測地点コード（ログのキー） | ログのキー `station=`・`code=` → `stationCode=`（`JmaTideTableClient` の `stationCode=` にそろえる） | ログ | `TideTableSource`、`TideTableCacheAdapter`、`TideStationAdapter`、テスト |
| R27 | 外部の取得にかかった時間（ミリ秒、ログのキー） | ExternalCall のログのキー `elapsedMs=` → `elapsedMillis=`。`Ms` は m/s だけに使い、ミリ秒は `Millis`（Java の `toMillis()` の慣習）にする | ログ | `ExternalCall`、各クライアントのテスト |

**直さないもの**（用語集に定義を書き分けるだけ）: R5（保存期限 = 予報の失効時刻。spot-comparison の要件 8.4 は承認済みの修正で対応済み）、R7〜R11、R14、R18、R19、R21〜R23。いずれも `naming.md` の規則か用語集の定義で区別する。

**公開 API への影響**: なし。`conditions::query`・`spots::query` の型・項目・列挙値は変わらないので、spot-comparison の再検証は要らない。

### マイグレーション V4

```sql
-- V4__rename_conditions_columns.sql
ALTER TABLE forecast_cache RENAME COLUMN lat_key TO latitude_key;
ALTER TABLE forecast_cache RENAME COLUMN lon_key TO longitude_key;
ALTER TABLE tide_station RENAME COLUMN latitude_deg TO latitude_degrees;
-- ...（latitude_min、longitude_deg、longitude_min も同じ）
ALTER TABLE tide_station RENAME CONSTRAINT tide_station_latitude_deg_check TO tide_station_latitude_degrees_check;
-- ...（ほかの 3 つの CHECK 制約も同じ）
```

- 列名の変更だけで、値は移さない（今回は DB の値の改名がない）。キャッシュの行と観測地点マスタの 239 件はそのまま残る
- リリース前なので 1 回のマイグレーションで変える。リリース後なら ADR-0016 に従い、列の追加 → コードの切り替え → 古い列の削除に分ける（`naming.md` の改名の規則に書く）
- 制約名は実装のときに V2・V3 の実際の名前を `pg_constraint` で確かめてから書く

## 初版の内容（要件 1.6、1.7）

- **core・spots・conditions**: research.md の付録 A の約 70 の概念を、承認済みの方針で具体化した日本語で載せる。英語名・コード上の場所・公開の範囲を付ける。今回の改名の元の名前は `avoid` に入れる（5.7）。コードに名前を持たない業務の概念（共通フッターの出典表示、利用者など）は、`en: null`・`code: []` で載せる（2026-12-19 決定）
- **comparison**: research.md の付録 C の語を、日本語と定義（spot-comparison の requirements の文）だけで載せる。spots・conditions と重なる語（★）は、comparison 側には載せず、`naming.md` の「用語集」の節で「ほかのコンテキストの語はそのファイルを見る」と案内する。ただし意味が変わる語（「運用者」）は comparison に別の定義を載せる（1.8）
- **公開の範囲**: 外部契約に当たる語は今はない。設定キー・DB・ログに出る語は「運用」、それ以外は「内部」

## エラー処理

| 場面 | 結果 | 示す内容 |
|---|---|---|
| YAML が読めない、キーが重複している | テストが失敗 | ファイル名と行 |
| スキーマの違反 | テストが失敗 | ファイル名、用語の `ja`、項目、違反の内容 |
| ファイルの中で `ja` か `en` が重複 | テストが失敗 | ファイル名と重複した値 |
| 生成した Markdown のずれ | テストが失敗 | ファイル名と、`./gradlew generateGlossaryDocs` を実行する案内 |
| コード上の場所が見つからない、英語名を含まない | テストが失敗 | 用語の `ja`・`en` と場所 |
| 使わない語が現れる | テストが失敗 | 語、用語の `ja`、現れた識別子と場所 |
| DB の識別子が形式に合わない | テストが失敗 | 識別子と種類（テーブル・列・制約） |

いずれも 1 回の実行ですべての誤りをまとめて示す（最初の 1 件で止めない）。

## テスト戦略

### 用語集の検査そのもののテスト
- `IdentifierTokens`: `isFresh`、`retry_not_before`、`tide-not-published-ttl`、`URLParser`、`OOSHIO` の分割。`containsSequence` が部分文字列（`stale` と `staleness`）で一致しないこと
- `GlossaryLoader`: 必須の項目がない、`exposure` が範囲外、キーが重複、`NO` を書いた値が文字列として読める、を小さな YAML の断片で確かめる（2.2）
- `GlossaryMarkdownRenderer`: `en` が null の用語が「未定」になる、同じ入力で同じ出力になる、索引に spec の対応が出る（1.7、1.9）

### 用語集の検査（本体）
- `GlossaryFormatTest`、`GlossaryDocumentsUpToDateTest`、`GlossaryCodeConsistencyTest`、`GlossaryDatabaseConsistencyTest` が、初版の用語集と改名後のコードに対してすべて成功する
- わざと壊した確認（実装時の RED）: 用語集の英語名を実在しない名前に変える、使わない語をコードに足す、Markdown を手で直す、の各場合に失敗すること

### 改名
- 改名の前後で、既存のテストがすべて成功する（5.5）。改名に伴ってテストの中の名前（設定キー、ログの文字列、列名、見本のファイル名）も直す
- `ConditionsMigrationTest`: V4 の適用後の列名と制約名を確かめるように直す
- `ConditionsPropertiesTest`: 新しい設定キー `tide-not-published-ttl` で既定値と検証が効くこと
- 地図の E2E（`./gradlew e2eTest`）: 地図の吹き出しに海側の方位が出ること（R17 の JS の変更）

## 移行とリスク

- **設定キーの変更（R6）**: 本番の環境変数は設定していない（既定値だけ）ので、本番の手順の変更はない。ローカルで `tide-not-found-ttl` を上書きしている人がいれば効かなくなる（今はいない）
- **列名の変更（V4）**: リリース前で本番の DB はない。ローカルの DB（compose の永続ボリューム）にも V4 が適用され、値は保たれる
- **使わない語の照合の限界**: メソッドの引数名とローカル変数名はクラスファイルから読めないので、照合の対象にしない。コードの内部のごく狭い範囲の名前なので、レビューで見る
- **使わない語の誤検出**: 一般語は使わない語にせず、範囲は既定でコンテキストの中に絞る。誤検出が出たら、使わない語の範囲か語を見直す（例外の仕組みは作らない）
- **AI が naming.md を読むか**: CLAUDE.md は毎回読まれるので、そこからの登録で足りると判断する。読まれていないと分かったら、そのときにスキルの側を見直す（ADR-0019 の見直す条件）

## 人向けの文書（docs）

- `docs/glossary/README.md`（生成）: 用語集の索引と使い方
- `docs/adr/0019-ubiquitous-language-glossary.md`: 用語集で管理し、日本語を正とし、YAML を正本にした判断
- `docs/README.md`: 構成の表に `glossary/` を足す
