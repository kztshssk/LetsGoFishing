# 命名の規約

[目的: 日本語の業務の語から英語名を推測せずに決め、名前の揺れを作らない。名前を変えるときの進め方をそろえる]

> 用語の一覧は持たない。用語は用語集（`docs/glossary/`）を正本とする。
> 判断の理由・比較した案・見直す条件は ADR を正本とする（[ADR-0019](../../docs/adr/0019-ubiquitous-language-glossary.md)、[ADR-0016](../../docs/adr/0016-flyway-backward-compatible-migration.md)、[ADR-0030](../../docs/adr/0030-generic-names-in-narrow-scope-only.md)）。判断を変えるときは、先に ADR を書いてからこのファイルを同期する。

## 用語集

- 正本は `docs/glossary/<コンテキスト>.yaml`（core・spots・conditions・comparison）。形は `docs/glossary/schema.json`。`.md` は生成物なので読まず、手で直さない
- 名前を付ける・使う前に、そのコンテキストの YAML を読む。英語名（`en`）・コード上の場所（`code`）・公開の範囲（`exposure`）・使わない語（`avoid`）・旧名（`legacyNames`）は YAML を正とする
- 用語集にある概念は、その英語名をそのまま使う。`avoid` の語は新しい名前に使わない。ほかのコンテキストの語はそのコンテキストのファイルを見る（comparison は spots・conditions と重なる語を持たない）
- 業務の概念だけを載せる。技術の用語（port、アダプタ、upsert など）と画面の文言（`i18n/*.properties`）は載せない
- YAML を変えたら `./gradlew generateGlossaryDocs` で `.md` を生成し直し、一緒に commit する。整合は `./gradlew test` の用語集の検査（`com.letsgofishing.glossary`）が確かめる

## 訳し方

- **日本語が正**: 日本語の語は具体的に書く（「処理」「データ」「情報」のような抽象語で済ませない）。英語名は日本語の意味から決め、1 つのコンテキストで 1 つの日本語に 1 つの英語名だけを対応させる
- **定着した英語を使う**: 業界で定着した英語（TTL、stale、backoff、window、timeout など）や外部の API の名前がある概念は、その英語を使う。英語を日本語から訳し直さない。日本語の側でその意味を具体的に書く
- **期間と期限を分ける**: 期間（長さ、`kind: duration`）と期限（時点、`kind: instant`）は別の用語にする。期間は `Ttl`・`Timeout`・`Backoff`・`Allowance` など長さの語、期限は何の境目かで選ぶ（失効 = `expiresAt`、禁止の終わり = `notBefore`）。状態（`BACKING_OFF` など）もさらに別の用語にする。新しく付ける期間（長さ）の名前に `Period` を使わない。波の周期（`wavePeriodS`）は対象外。既存の `INVALID_PERIOD`・`conditions.invalid-period` は公開 API の値として残し、用語集の `legacyNames` に記録する
- **単位を名前に入れる**: 数値の項目には単位の接尾辞を付ける（`Ms` = m/s だけ、`Millis` = ミリ秒（Java の `toMillis()` の慣習）、`S` = 秒、`M` = m、`Cm`、`Mm`、`Km`、`Deg` = 度、`C` = ℃。例: `windSpeedMs`、`elapsedMillis`、`seawardBearingDeg`）。`Duration` 型の値は型が単位を持つので接尾辞を付けない。数値で持つミリ秒は `Millis` を付ける。「X あたり」の書き方（`Per`）は、割合の単位が複数出てきたときに決める。度分の「度の部分・分の部分」は単位ではないので `degrees`・`minutes` と書く。`Min`/`Max` は最小・最大だけに使う
- **略語**: 定着したもの（`id`、`url`、`http` など）だけ。`lat`・`lon` のような略は使わず `latitude`・`longitude` と書く
- **汎用の名前**: 汎用の名前（`result`・`value`・`item` など）は、数行のラムダや変換の中のように、意味が周りから明らかな狭い範囲でだけ使う。それより広い範囲では、何の結果・何の値かを名前に入れる。1 つの値を包む値オブジェクトの要素（`SpotName.value`）、どんな値でも受け取る補助メソッドの引数（`requireNonNull(value, field)`）、フレームワークが決めた引数は、型・メソッド名が意味を与えるので狭い範囲とみなす
- **型の中で型名を繰り返さない**: `TideStation.code`（`TideStation.stationCode` にしない）。対象はその型自身の属性だけで、別の型を指す名前（`SpotJpaEntity.spotType`、列 `spot.spot_type` など）は対象外。用語集の英語名どおりの名前は、代表の場所に 1 つあればよい
- **列挙値**: Java は `UPPER_SNAKE_CASE`、DB に保存する値も同じ綴りにする（`NOT_PUBLISHED`）。エラーコードは `<モジュール>.<内容>` の kebab-case（`spots.not-found`）
- **操作の名前**: 業務の動詞を使う（編集 = `revise`）。汎用の `update`・`process`・`handle` で業務の操作を表さない。`with…`（値を 1 つ変えた複製を返すメソッド）は Java の慣用で、名前の揺れとして扱わない
- **例外の名前**: 業務ルールの違反の 1 種類（エラーコードを持つもの）は、英語名を違反の内容にして `Exception` を付けない（`DuplicateSpotName` → クラス `DuplicateSpotNameException`、エラーコード `spots.duplicate-name`）。エラーコードを持たない失敗や、複数の違反をまとめる型は、クラス名をそのまま英語名にする（`SpotStorageException`、`InvalidConditionsQueryException`）
- **ログ**: ソース名（`source=` の値）は外部の API の名前にする（`jma-tide-table`、`open-meteo-marine`）。ログのキーは 1 つのキーに 1 つの意味（`status=` は潮位表の記録の状態、HTTP の状態は `httpStatus=`）、1 つの概念に 1 つのキー（潮位観測地点コードは常に `stationCode=`）。キーは camelCase
- **コードに名前を持たない概念**（出典表示、利用者など）は、英語名を作らず `en: null`・`code: []` で載せる

## 改名の規則

名前に依存している相手の段階と、リリースの前後で進め方を決める。

| 依存している相手 | 例 | リリース前 | リリース後 |
|---|---|---|---|
| コードの内部 | domain・application の型、private の名前、引数 | 通常の変更 | 通常の変更 |
| 自分たちの運用 | モジュール間の公開 API、DB の列・値、設定キー、ログのソース名とキー、監視、手順書 | spec として直す | spec として直す。DB は ADR-0016 の順に、リリースを分けて（列の追加 → コードの切り替え → 古い列の削除）直す。監視の検索条件と手順書も同時に直す |
| 外部の契約 | 外部に公開した URL・API、外部連携の項目、利用者のブックマーク | spec として直す | 原則として変えない。`legacyNames` に記録し、境界で変換する。変えるなら ADR を書き、版を分けて非推奨の期間を設ける |

- 元の名前は、コードから消したら `avoid` に、変えられずに残すなら `legacyNames` に記録する
- `avoid` の照合は既定で単語の列（`match: tokens`）。新しい名前が元の名前の単語の列を含む場合（`jma-tide` → `jma-tide-table`、`bearingDeg` → `seawardBearingDeg`）や、元の名前が一般語（`from`、`reason`、`origin`）の場合は `match: exact` にする
- 元の名前が、ほかの種類の識別子では正当な名前として残る場合（ログのキーの `station=` と Java の要素の `station`）は、`target: log-key` などで照合する種類を絞る
- 一般語（`stale`、`source` など）そのものは `avoid` にしない。誤検出が出たら、例外の仕組みを作らず、語・`match`・`target`・`scope` を見直す
- 改名したら、名前を参照している spec（requirements・design）、steering、`docs/` を同じ変更でそろえる。名前の変更以外に振る舞いを変えない

## DB の命名規則

- テーブル名・列名・制約名は `^[a-z][a-z0-9_]*$`（英小文字で始まる snake_case）
- テーブルは単数形（`spot`、`tide_station`、`forecast_cache`）
- 列はコード上の項目名の snake_case にし、単位の接尾辞も同じにする（`seawardBearingDeg` ↔ `seaward_bearing_deg`）。略さない（`latitude_key`）
- 主キーの制約名は `<テーブル>_pkey`。そのほかの制約名は `<テーブル>_<列>_<種類>`（一意 = `key`、CHECK = `check`）。列名を変えたら制約名も同じマイグレーションで変える
- 適用済みのマイグレーションは書き換えない。名前と値の変更は新しいマイグレーションで行う（DB の値の変更は既存の行を新しい値に移す）

## 用語集の育て方

| フェーズ | 用語集に足すもの |
|---|---|
| requirements | 用語集にない業務の語の `ja` と `definition`（`en: null`、`code: []`）。同じ日本語がほかのコンテキストで別の意味なら、自分のコンテキストに別の用語として載せる |
| design | 決めた `en`、`code`（`種類:名前`。種類は `java`・`config`・`db`・`db-value`・`log`・`log-key`・`error`）、`exposure`、`kind`。モジュールのコードがまだないときは、design.md の表で承認を受け、そのコードを作るタスクで YAML に書く（用語集の検査がコード上の場所の実在を確かめるため） |
| 実装 | コードを用語集どおりに書き、用語集の検査を通す。用語集と食い違う名前が必要になったら、先に design と用語集を直す |
| 既存の名前の変更 | 上の改名の規則で進め方を決め、元の名前を `avoid` か `legacyNames` に記録する |

- 用語集の差分は、そのフェーズの成果物（requirements・design）と一緒に人の承認を受ける
- 新しい spec は、用語集の `specs` に自分の spec 名を足し、どのコンテキストの語を持つかを示す

---
_用語の一覧と各語の定義は `docs/glossary/` を見る。このファイルには規則だけを書く_
