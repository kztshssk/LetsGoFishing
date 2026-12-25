# 調査と設計判断の記録

---
**目的**: spot-registry の技術設計の根拠となる調査結果、比較した案、判断の理由を残す。

**使い方**: design.md には結論だけを書き、比較や調査の詳細はここに置く。
---

## 概要
- **機能**: `spot-registry`
- **調査の範囲**: 新規機能（コードのない状態から作る）。アプリ全体の共通基盤（`core`）を含むため、フル調査を行った
- **主な発見**:
  - Spring Boot 4.2.0 は 2026-11 に GA になったと報じられているが、Spring Modulith 2.2 は RC1（2026-10）までしか確認できない。Modulith 2.1（GA、Boot 4.1 向け）と組み合わせる Spring Boot 4.1.x を採用する
  - htmx 4 は開発中、Leaflet 2.0 は beta のまま。安定版の htmx 2.0.x と Leaflet 1.9.4 を使う
  - 地図まわりの要件（クリック・ドラッグ・方位の矢印・地図による方位指定・全マーカーが収まる表示）はブラウザ側でしか検証できない。Playwright for Java による少数の E2E テストを別タスクとして設ける

## 調査の記録

### Spring Boot と Spring Modulith の版の組み合わせ
- **きっかけ**: tech.md は「Spring Boot 4.x」としか決めていない。Modulith の対応版に合わせる必要がある
- **参照した情報**:
  - [Spring Boot 4.1.0 available now](https://spring.io/blog/2026/06/10/spring-boot-4/)、[Spring Boot 4.1.2 available now](https://spring.io/blog/2026/10/23/spring-boot-4-1-2-available-now/)
  - [Spring Boot 4.2.0-RC1 available now](https://spring.io/blog/2026/10/23/spring-boot-4-2-0-RC1-available-now/)、[endoflife.ai: Spring Boot 4.2](https://endoflife.ai/spring-boot/4.2)
  - [Spring Modulith 2.1 GA](https://spring.io/blog/2026/06/11/spring-modulith-2-1-ga-2-0-7-and-1-4-12-released/)、[Spring Modulith 2.2 RC1](https://spring.io/blog/2026/10/23/spring-modulith-2-2-rc1-2-1-2-2-0-9-and-1-4-14-released/)
- **わかったこと**:
  - Spring Boot 4.1 は 2026-06 に GA。最新のパッチは 4.1.2（2026-10-23）
  - Spring Boot 4.2.0 は 2026-11-19 に GA と第三者の情報にあるが、公式の告知は RC1 までしか確認できなかった
  - Spring Modulith 2.1 は Boot 4.1 に合わせて GA。2.2 は RC1 まで確認した
  - Modulith 2.0 から jMolecules 2025.0 系に上がっている
- **設計への影響**: Spring Boot 4.1.x と Spring Modulith 2.1.x を採用する。Modulith 2.2 の GA を確認したら、Boot 4.2 と一緒に上げる（リスクに記載）

### 画面まわりのライブラリ（htmx、Leaflet）
- **きっかけ**: tech.md は htmx と Leaflet を採用するとしているが、版は決めていない
- **参照した情報**: [htmx quirks（responseHandling の例）](https://htmx.org/quirks/)、[htmx 4 の移行ガイド](https://four.htmx.org/migration-guide-htmx-4/)、[Leaflet 2.0 alpha の告知](https://leafletjs.com/2025/05/18/leaflet-2.0.0-alpha.html)、[Leaflet 2.0 への移行ガイド](https://unpkg.com/leaflet@2.0.0-beta.5/MIGRATION.md)
- **わかったこと**:
  - htmx 2 は `htmx.config.responseHandling` で、ステータスごとに差し替えるかどうかを決められる。422 などを差し替える設定例が公式にある
  - htmx 4 では `responseHandling` が廃止され、`hx-status` などに置き換わる。まだ開発中
  - Leaflet 2.0 は beta が続いている（グローバルの `L` の廃止、ES モジュール化）。安定版は 1.9.4
- **設計への影響**:
  - htmx 2.0.x を使い、`responseHandling` の設定は `core` の1つのスクリプトにまとめる。htmx 4 へ移るときは、そのファイルだけを書き換えればよい
  - Leaflet 1.9.4 を使い、地図の生成は `core` の `base-map.js` にまとめる。Leaflet 2.0 へ移るときの影響をここに閉じる

### 画面ライブラリの配り方
- **きっかけ**: CDN から読み込むか、アプリから配るかを決める
- **わかったこと**: WebJars（`org.webjars.npm:*`）を使うと、Gradle で版を固定でき、アプリと同じオリジンから配れる。`webjars-locator-lite` を入れると、パスに版を書かずに済む
- **設計への影響**: htmx と Leaflet は WebJars で取り込む。テストでも外部の CDN に出ない。CloudFront では `/webjars/**` も静的ファイルとしてキャッシュしてよい（deployment への申し送り）

### ヘキサゴナルの検査（jMolecules + ArchUnit）
- **きっかけ**: architecture.md は、規約を検査するテストを spot-registry で最初に用意するとしている
- **参照した情報**: [jmolecules-archunit](https://central.sonatype.com/artifact/org.jmolecules.integrations/jmolecules-archunit)、[jMolecules Hexagonal Architecture](https://learning-jmolecules.pages.dev/jmolecules-hexagonal)
- **わかったこと**:
  - jMolecules は `org.jmolecules.architecture.hexagonal` に `@PrimaryPort`、`@SecondaryPort`、`@PrimaryAdapter`、`@SecondaryAdapter` などの注釈を持つ
  - 検査は `jmolecules-archunit` の `JMoleculesArchitectureRules` で行う
- **設計への影響**: 入力 port と出力 port は型に注釈を付け、アダプタはパッケージ（`package-info.java`）に注釈を付ける。`ensureHexagonal()` の正確な名前と挙動は実装時に確かめる（下の「実装時に確かめること」）

### 地図の操作と OSM タイルの利用条件
- **きっかけ**: 要件 1.1〜1.2、3.3〜3.5、4.2〜4.4、8.3〜8.4
- **わかったこと**:
  - Leaflet の標準の `TileLayer` は、表示範囲に必要なタイルだけを読み込む。先読みのプラグインを使わなければ、OSM の利用条件（一括の先読みとオフライン保存の禁止）を守れる
  - Web メルカトルは角度を保つので、地図上の矢印を方位の角度だけ回転させれば、その地点での真方位と一致する。矢印は回転させた `DivIcon` で描く
  - 2点間の方位は大圏の初期方位の式で求め、整数に丸めて 0〜359 に収める
  - Leaflet のポップアップに文字列の HTML を渡すと、利用者が入力した名前でスクリプトを差し込まれるおそれがある。ポップアップの中身は DOM の要素と `textContent` で作る
- **設計への影響**: 方位の計算はブラウザ側の小さな純粋関数（`geo.js`）にする。E2E テストではタイルの要求を Playwright で差し止め、空の画像を返す（テストからネットワークに出ない）

### 名前の並び順
- **きっかけ**: 要件 4.1、7.2 の「名前順」
- **わかったこと**: PostgreSQL の `ORDER BY` は DB の照合順序に左右される。ローカル（Docker）、テスト（Testcontainers）、RDS で照合順序が同じとは限らない
- **設計への影響**: 並び順はドメインの比較関数（`java.text.Collator` の日本語ロケール。同じ順位なら識別子で決める）で決め、DB の照合順序に頼らない。件数は数十件の想定なので、全件を読んでから並べても問題ない

## アーキテクチャの方式の比較

| 案 | 内容 | 長所 | 短所・制約 | 備考 |
|---|---|---|---|---|
| ヘキサゴナル（採用） | ports & adapters。中心は素の Java | 基幹システムの予行練習という目的に合う。アダプタを差し替えやすい | CRUD に対して変換の手間が多い | steering（architecture.md）の方針 |
| レイヤード（Controller → Service → Repository） | Spring の一般的な形 | 書く量が少ない | ドメインが JPA に依存しやすい | steering と合わないので不採用 |

## 設計判断

### 判断: Spring Boot 4.1.x + Spring Modulith 2.1.x を使う
- **背景**: Boot 4.2 は GA と報じられているが、Modulith の対応版（2.2）の GA を確認できない
- **比較した案**:
  1. Boot 4.2.0 + Modulith 2.2 — 最新だが、Modulith 2.2 の GA が未確認
  2. Boot 4.1.x + Modulith 2.1.x — どちらも GA を確認できた
- **採用した案**: 2
- **理由**: 規約の検査（Modulith の `verify()`）は土台なので、確実に動く組み合わせを優先する
- **トレードオフ**: 4.2 の新機能（実行可能 jar の起動の高速化など）は後回しになる
- **今後の対応**: Modulith 2.2 の GA を確認したら、Boot 4.2 と一緒に上げる

### 判断: `core` を Spring Modulith の「開いたモジュール」にする
- **背景**: `core` には `Coordinates`、`BusinessException`、`NavigationItem` などの共通の値と、画面の部品をサブパッケージ（`core.web` など）に分けて置く。Modulith の既定では、サブパッケージは他のモジュールから見えない
- **比較した案**:
  1. 全部を `core` の直下に置く — パッケージが平らになり、Web の部品と素の値が混ざる
  2. 名前付きインターフェース（`@NamedInterface`）で公開する範囲を決める — 宣言が増える
  3. `@ApplicationModule(type = Type.OPEN)` で `core` 全体を公開する
- **採用した案**: 3
- **理由**: `core` は機能モジュールに依存しない共有の土台で、隠す内部がほとんどない。機能モジュール（`spots` など）は閉じたままにする
- **トレードオフ**: `core` の内部の型にも依存できてしまう。`core` を Web やドメインの便利置き場にしないよう、レビューで確かめる

### 判断: 識別子は UUID をアプリ側で振る
- **背景**: 釣り場の識別子は他のモジュールに渡り、spot-comparison の画面の URL にも出る
- **比較した案**:
  1. DB の連番（identity） — 保存するまでドメインのオブジェクトに識別子がない
  2. UUID をアプリで振る
- **採用した案**: 2（`SpotId.generate()`、`UUID.randomUUID()`）
- **理由**: 保存の前後でドメインのオブジェクトの形が変わらない。将来モジュールを別サービスに切り出すときも、DB の連番に依存しない
- **トレードオフ**: URL が長くなる。少人数の利用なので問題にならない

### 判断: 入力の検証は Web の入力アダプタで行い、上限などの値は公開 API の定数を共有する
- **背景**: error-handling.md は、入力の誤りを Bean Validation で扱い、ドメインの不変条件の違反を想定外の失敗とするとしている。上限（名前 50 文字など）をフォームとドメインの2か所に書くと、片方だけ直す事故が起きる
- **採用した案**: 公開 API に `SpotConstraints`（定数だけのクラス）を置き、フォームの注釈とドメインの値オブジェクトの両方がそれを参照する。名前の重複（2.2）は業務ルールなのでユースケースで判定する
- **理由**: 入力アダプタはドメインのサブパッケージに依存できない（architecture.md）。公開 API の定数なら、どちらからも参照できる
- **補足**: 要件 2.9（エラーのある項目をすべて示す）のため、入力の誤りがあるときも、入力アダプタは `ManageSpotsUseCase.isNameAvailable` を呼び、重複していれば名前欄のエラーに加える。判定そのものはユースケースが行う

### 判断: 文字数は Unicode のコードポイントで数える
- **背景**: 要件の「50文字」「1000文字」。Java の `String.length()` は UTF-16 の単位で数えるので、絵文字が2文字になる。PostgreSQL の `varchar(n)` は文字（コードポイント）で数える
- **採用した案**: コードポイントで数える独自の制約注釈（`@MaxCodePoints`）を使う
- **理由**: 画面の検証と DB の上限を一致させる

### 判断: 保存の失敗（1.8）はフォームを再表示する
- **背景**: error-handling.md では、DB の障害は「想定外の失敗」として共通のハンドラで 500 にする。しかし要件 1.8 は、入力した値を保ったままフォームを再表示することを求めている
- **採用した案**: 永続化アダプタが `DataAccessException`（一意制約の違反を除く）を捕まえ、公開 API の `SpotStorageException`（非検査例外。`BusinessException` ではない）に変えて投げる。フォームのコントローラーだけがこれを捕まえ、ステータス 503 でフォームを再表示する。ERROR のログはそのコントローラーで1回だけ出す
- **理由**: 入力アダプタに永続化の技術（Spring Data の例外）を知らせずに、要件を満たせる
- **トレードオフ**: error-handling.md の「想定外の失敗は共通のハンドラ」からの例外になる。対象は釣り場の保存フォームだけとし、design.md に明記する

### 判断: 一意制約の違反は永続化アダプタの中で業務例外に変える
- **背景**: 重複の確認と保存の間に別の利用者が同じ名前で保存すると、DB の一意制約に違反する。JPA は通常コミットのときに SQL を流すので、例外がアダプタの外（トランザクションの境界）で起きてしまう
- **採用した案**: 永続化アダプタは `saveAndFlush` で SQL をすぐに流し、`DataIntegrityViolationException` を捕まえて `DuplicateSpotNameException` に変える
- **理由**: 技術の例外をアダプタの中で出力 port の約束に変える（error-handling.md の層ごとの扱い）

### 判断: 状態をサーバーのセッションに持たない
- **背景**: 削除のあとの「削除しました」「見つかりませんでした」の表示（6.2、6.4）に、Spring のフラッシュ属性を使うと HTTP セッションに依存する。ECS のローリング更新では新旧のタスクが同時に動くので、アプリはステートレスにする（tech.md）
- **採用した案**: 一覧の URL に告知の種類を付ける（`/spots?notice=deleted`）。告知の種類は列挙（`SpotNotice`）で受け取り、文言はメッセージファイルから引く。利用者の入力を画面にそのまま出すことはない
- **理由**: セッションなしで PRG と htmx の `HX-Redirect` の両方に使える

### 判断: 同時に編集したときは後勝ちにする
- **背景**: 要件は、同時に編集したときの競合の検出を求めていない（5.4 で、削除済みの釣り場の扱いだけを決めている）
- **採用した案**: 楽観ロック（版の列）は入れず、後から保存した内容で上書きする
- **理由**: 要件にない画面と処理を増やさない（設計の単純化）
- **今後の対応**: 仲間の間で上書きが問題になったら、要件を追加して版の列を足す（列の追加は後方互換のマイグレーションでできる）

### 判断: 画面の骨格は Thymeleaf の標準のフラグメントで作る
- **比較した案**: Thymeleaf Layout Dialect（追加の依存） / 標準のフラグメントに引数を渡す方式
- **採用した案**: 標準のフラグメント（`layout(title, content, scripts)`）
- **理由**: 依存を増やさずに、後続の機能が同じ骨格を使える（8.10）

### 判断: ナビゲーションは各モジュールが Bean で登録する
- **背景**: `core` は機能モジュールに依存できない（architecture.md）が、共通ヘッダーには主要な画面へのリンクが必要（8.1）
- **採用した案**: `core` は `NavigationItem`（表示名、パス、並び順）を集める `NavigationRegistry` を持ち、各モジュールは自分の `config` で `NavigationItem` の Bean を登録する。レイアウトは `${@navigationRegistry.items()}` で参照する
- **理由**: 後続の機能を足すときに `core` を変更しなくて済む（architecture.md の「組み立てとライフサイクル」）。Bean の参照にすると、Spring Boot のエラー画面（`BasicErrorController`）でもナビゲーションを出せる

### 判断: 地図の操作の検証に Playwright for Java を使う
- **背景**: tech.md には、ブラウザで動く JavaScript を検証する手段が決まっていない。地図の要件（1.1、1.2、3.3〜3.5、4.2〜4.4、6.1〜6.3）はブラウザでしか確かめられない
- **比較した案**:
  1. 手動で確認する — 退行に気づけない
  2. JavaScript の単体テストの環境（Node.js と Vitest など）を足す — Java だけで完結させる方針（ADR-0003）に反する
  3. Playwright for Java で、少数の E2E テストを書く
- **採用した案**: 3。`src/e2eTest/java` の別のソースセットと `./gradlew e2eTest` タスクにし、通常の `./gradlew test` とは分ける
- **トレードオフ**: CI でブラウザのダウンロードが必要になり、時間がかかる
- **今後の対応**: 判断は ADR-0017（ステータス: 採用（実装前））に残し、tech.md の「テスト」と deployment.md の「CI/CD の流れ」に同期した。CI ではプルリクエストのたびに実行する（設計レビューの指摘3を受けて追記）

### 判断: 他のモジュールに渡す型を名前付きインターフェース `spots::query` に絞る（設計レビューの指摘1）
- **背景**: モジュールの直下はすべて公開 API になるので、書き込みの入力 port（`ManageSpotsUseCase`）も後続のモジュールから呼べてしまう。「他機能には読み取りだけを渡す」（要件 7）という境界を、レビューではなく検査で守りたい
- **比較した案**:
  1. 書き込みの入力 port を `application` に移す — steering（入力 port は直下に置く）と合わない
  2. ArchUnit で、他のモジュールから使ってよい型を列挙する — Modulith の宣言と二重になる
  3. Spring Modulith の名前付きインターフェース（`@NamedInterface("query")`）を読み取りの型に付け、後続のモジュールは `allowedDependencies = {"core", "spots::query"}` と宣言する
- **採用した案**: 3。対象は `FindSpotsUseCase`、`SpotView`、`SpotId`、`SpotType`
- **理由**: 入力 port の置き場所の規約を変えずに、Modulith の `verify()` だけで境界の違反を検出できる
- **今後の対応**: 型に名前付きインターフェースを付けたとき、直下のほかの型がどう扱われるか（暗黙の公開が残るか）を実装時に確かめる。後続のモジュールが `spots::query` 以外に依存すると `verify()` が失敗することを、`ModularityTest` で確かめる

### 判断: DB からの復元では、登録・編集の業務ルールを検査しない（設計レビューの指摘2）
- **背景**: 日本周辺の範囲や文字数の上限を、`Spot` を作るたびに検査すると、後でルールを狭めたときに保存済みの行が読めなくなり、一覧画面が全員に対して失敗する。後方互換で進める方針（ADR-0016）とも合わない
- **採用した案**: 登録・編集（`Spot.register`、`revise`）では業務ルールを検査し、永続化アダプタからの復元（`Spot.restore`）では構造上の制約（DB の制約と同じ範囲）だけを検査する
- **理由**: 業務ルールは「新しく受け付ける値」への約束であり、保存済みのデータの読み出しを止める理由にしない
- **トレードオフ**: 今のルールに合わない釣り場が一覧に残りうる。次に編集したときに新しいルールで検査される

### 判断: 前後の空白は `String.strip()` で除く（設計レビューでの補足）
- **背景**: 日本語の入力では、名前の前後に全角スペース（U+3000）が入りやすい。`String.trim()` は U+0020 以下の文字しか除かない
- **採用した案**: フォームの `@InitBinder` とドメインの `SpotName`・`TideStationCode` の両方で `String.strip()`（`Character.isWhitespace` の空白）を使う
- **理由**: 入力アダプタとドメインで空白の定義がずれると、名前の重複の判定（2.2）がずれる

### 判断: フォーマッタは Spotless + palantir-java-format にする
- **背景**: tech.md は「Spotless のルールは spot-registry の design で決める」としている
- **比較した案**: google-java-format（インデント 2、100 桁） / palantir-java-format（インデント 4、120 桁。Spring のコードに近い見た目）
- **採用した案**: palantir-java-format。あわせて、使っていない import の削除、行末の空白の削除、ファイル末尾の改行を行う。ワイルドカード import は禁止する（structure.md）
- **理由**: ラムダやメソッドチェーンの多い Spring のコードで読みやすい

### 判断: モジュール構成の図を Documenter でコードから生成する（設計の承認後に追加）
- **背景**: 基幹システムの規模では手書きの図がすぐ破綻するため、「アーキテクチャをコードとして管理する」型を本番の前に試す（2026-12-13 のユーザーの方針）
- **採用した案**: Spring Modulith の `Documenter` で図と Canvas を `docs/architecture/generated/` に生成してコミットし、PlantUML で SVG に変換する。CI で生成し直して差分がないことを確かめる
- **理由と比較**: ADR-0018 を正本とする
- **確かめること**: Spring Modulith 2.1 の `Documenter` は PlantUML（C4 が既定）で出力する（context7 で確認）。出力先の変更方法と、Graphviz なしで SVG に変換できるかは実装時に確かめる

## 設計の統合（design-synthesis）

### 一般化
- 「一覧」「比較対象だけの一覧」「識別子で1件」（7.1〜7.3）は、同じ `SpotView` を返す読み取りの入力 port（`FindSpotsUseCase`）にまとめた
- 登録と編集（1.3、5.2）は同じ入力 `SpotDraft` と同じ検証を使う。フォームのテンプレートも1つにする
- 地図の生成（タイル、出典表示、日本全体の表示）は、後続の機能も使う `core` の `base-map.js` にまとめた

### 作るか、既存のものを使うか
- 方位の計算: ライブラリ（Turf.js など）は使わず、大圏の初期方位の式を十数行で書く。依存を増やすほどの量ではない
- 画面の骨格: Layout Dialect を使わず、Thymeleaf の標準機能で足りる
- ローカルの DB: Spring Boot の Docker Compose 対応（`spring-boot-docker-compose`）を使い、`./gradlew bootRun` で PostgreSQL も起動する（8.5 の「サーバーを起動するだけ」）
- 要求 ID: Spring Boot のトレース機能は入れず、小さなフィルタで MDC に入れる（error-handling.md の方針どおり）

### 単純化
- 書き込みのユースケースは、登録・編集・比較対象の切り替え・削除を1つの入力 port（`ManageSpotsUseCase`）にまとめた
- 作成日時・更新日時の列は、要件にないので持たない
- 楽観ロックは入れない（上の判断）
- CSP などのセキュリティヘッダーは入れない（要件になく、Leaflet のインラインスタイルとの調整が必要になる）。必要になったら `core` に追加する

## リスクと対策
- Spring Boot 4 系の新しいスターター名（モジュール化された `spring-boot-starter-webmvc`、`spring-boot-starter-flyway` など）や Jackson 3 の扱いに、実装時に戸惑う — 実装の最初のタスクで、空のアプリが起動しテストが通ることを確かめる
- `ensureHexagonal()` などの jMolecules の API 名が、調べた資料と違う — 最初の検査のテストで確かめ、違っていれば design の該当箇所を直す
- E2E テストがタイルの読み込みや非同期の描画で不安定になる — タイルを差し止め、地図の状態は DOM の属性（`data-*`）で確かめる
- `core` を開いたモジュールにしたことで、何でも `core` に置かれる — `core` に置いてよいもの（素の値、画面の骨格、横断的なフィルタとハンドラ）を design に明記した

## 実装時に確かめること
- jMolecules の注釈と `JMoleculesArchitectureRules.ensureHexagonal()` の正確な API
- Spring Boot 4.1 で、Bean Validation のメッセージが `MessageSource`（`i18n/*.properties`）から引かれること
- htmx 2.0.x の最新のパッチの版と、`responseHandling` の既定値
- `webjars-locator-lite` での、版なしのパス（`/webjars/leaflet/dist/leaflet.js`）
- 直下の型に `@NamedInterface("query")` を付けたときの Spring Modulith の扱い（名前付きでない直下の型が他のモジュールから見えなくなるか）

## 参照
- [Spring Boot 4.1.0 available now](https://spring.io/blog/2026/06/10/spring-boot-4/) — 採用する版
- [Spring Modulith 2.1 GA](https://spring.io/blog/2026/06/11/spring-modulith-2-1-ga-2-0-7-and-1-4-12-released/) — 採用する版
- [htmx quirks](https://htmx.org/quirks/) — `responseHandling` の設定例
- [Leaflet 2.0 への移行ガイド](https://unpkg.com/leaflet@2.0.0-beta.5/MIGRATION.md) — 2.0 に移るときの影響
- [jmolecules-archunit](https://central.sonatype.com/artifact/org.jmolecules.integrations/jmolecules-archunit) — ヘキサゴナルの検査
- ADR-0017（地図の操作を Playwright for Java の E2E テストで検証する。採用（実装前））
- ADR-0003（Java + Spring Boot）、ADR-0004（機能モジュールとヘキサゴナル）、ADR-0005（3領域と一方向の依存）、ADR-0008（外部の障害を値で返す）、ADR-0015（認証なし）、ADR-0016（後方互換のマイグレーション）

---

## 改訂 #53: 地図の初期範囲（要件 9）

### 概要
- **調査の範囲**: 既存機能の拡張（軽い調査）。統合点は `spot-form-map.js:216` と `spot-list-map.js` の 0 件の分岐、`base-map.js` の `showJapan`。公開 API（`spots::query`）、DB、共通レイアウトには触れない
- **主な発見**:
  - 国土地理院の逆ジオコーダは、地理院地図から使うことを主に想定したもので、「必ずしも常にまた長期的に提供できるとは限らない」「仕様や利用方法は予告なく変更する場合がある」とされている（gsimaps issue #29 の回答）。現在地を外部に送ることにもなるので採らない
  - 国土数値情報の行政区域（N03）は CC BY 4.0 互換（政府標準利用規約 2.0 準拠）で商用も可だが、出典の表示が要る。全国のファイルは 766MB（2026 年版の GML）
  - Natural Earth はパブリックドメインで出典の表示が要らない。1:10m の Admin 1 に各国の第1級の行政区画が入っている。日本の 47 都道府県がそろうかは実装時に確かめる
  - 東京都の全体は小笠原諸島（沖ノ鳥島、南鳥島）まで入るので、全体が収まる範囲では地図の大半が海になる

### 調べたこと

#### 現在地から都道府県を求める方法
- **調べた資料**: [国土数値情報 行政区域データ（2026 年版）](https://nlftp.mlit.go.jp/ksj/gml/datalist/KsjTmplt-N03-2026.html)、[国土数値情報の利用規約（政府標準利用規約準拠版）](https://nlftp.mlit.go.jp/ksj/other/agreement_01.html)、[gsimaps issue #29](https://github.com/gsi-cyberjapan/gsimaps/issues/29)、[地理院地図の利用規約](https://maps.gsi.go.jp/help/termsofuse.html)、[Natural Earth Admin 1 – States, Provinces](https://www.naturalearthdata.com/downloads/10m-cultural-vectors/10m-admin-1-states-provinces/)
- **わかったこと**: 上の「主な発見」のとおり。N03 には簡略化した版がなく、都道府県ごとのファイルでも数 MB〜数十 MB ある
- **設計への影響**: 境界データを同梱し、自分のサーバーで判定する。データは Natural Earth を使い、要件 8.2（出典は3つ）を変えない

#### Geolocation API の振る舞い
- **わかったこと**: 安全なコンテキスト（HTTPS、localhost）だけで動く。`timeout` は許可の確認が済んでから数えるので、「地図を表示してから 10 秒」（9.5）は自前のタイマーで数える必要がある。`Permissions-Policy` で `geolocation` を禁じると常に失敗する
- **設計への影響**: 自前のタイマーを持つ。`Permissions-Policy` を足す変更を再検証の条件にした。ローカルの常用（`127.0.0.1:18080`）と本番（CloudFront の HTTPS）はどちらも安全なコンテキスト

### 方式の比較

| 案 | 内容 | 長所 | 短所・リスク | 判断 |
|---|---|---|---|---|
| 外部の逆ジオコーダ（国土地理院） | ブラウザから現在地を送り、市区町村コードの先頭2桁で都道府県を得る | データを持たない。境界が正確 | 外部からの利用は想定外で、長期の提供の保証がない。現在地を外部に送る。E2E で差し止めが要る | 採らない |
| N03 を同梱 | 国土数値情報を簡略化して同梱する | 境界が正確 | 出典の表示が増え、要件 8.2 の改訂が要る。元データが大きく、簡略化の手間が大きい | 採らない（利用者の判断） |
| Natural Earth を同梱し、サーバーで判定 | 1:10m の Admin 1 を簡略化して GeoJSON で同梱し、Java で点が多角形に入るか判定する | 出典の表示が要らない。判定のロジックを JUnit で速く確かめられる。ブラウザには範囲の4つの値だけを返す | 海岸線が粗く、海岸のすぐそばは海上と判定されうる。現在地が自分のサーバーには届く | **採る** |
| Natural Earth を同梱し、ブラウザで判定 | GeoJSON を静的ファイルで配り、JS で判定する | 現在地がサーバーにも届かない | 地図を開くたびに境界データ（最大 1MB）を読み込む。プロジェクトに JS の単体テストの仕組みがなく、判定を E2E でしか確かめられない | 採らない |

### 設計判断

#### 判断: 都道府県の判定は、同梱した Natural Earth の境界データでサーバーが行う
- **背景**: 要件 9.3、9.6、9.9。現在地を外部に送らず、出典の表示を増やさない
- **比較した案**: 上の表
- **採った案**: `FindInitialMapExtentUseCase` → `PrefectureAreaSource`（出力 port）→ クラスパスの GeoJSON を読む出力アダプタ。判定（偶奇則）は `domain` の素の Java
- **理由**: ヘキサゴナルの形に沿い、データの入手元を変えるとき（N03 に替える、外部のサービスにする）も出力アダプタの差し替えで済む。基幹の規模でも、外部への個人の位置の送信を避ける設計は通用する
- **引き換え**: 海岸線の精度（1/1000 万）。境界データの更新は手で行う
- **確かめること**: 47 都道府県がそろうこと。代表的な地点の判定（design のテスト戦略）。ファイルが 1MB 以下に収まる簡略化の度合い。ADR-0027 に記録する

#### 判断: 本土から遠く離れた島々は別の区域に分ける（要件 9.3 のただし書き）
- **背景**: 東京都の全体は北緯 20 度（沖ノ鳥島）から 35.9 度、東経 136 度から 154 度（南鳥島）に及ぶ
- **比較した案**: (1) 要件どおり全体 (2) 遠く離れた島々を分ける。利用者が (2) を選び、要件 9.3 を改訂した
- **採った案**: 東京都（本土 / 伊豆諸島 / 小笠原諸島）、鹿児島県（本土 / トカラ列島・奄美群島）、沖縄県（沖縄諸島 / 宮古・八重山諸島 / 大東諸島）。島の代表点の緯度・経度で、データを作るときに割り当てる
- **引き換え**: 分け方は手で決めた表で、データを作り直すときに見直す

#### 判断: 現在地は要求の本文（POST）で送り、URL に入れない
- **背景**: 要件 9.9。GET のクエリ文字列は ALB・CloudFront のアクセスログや、ブラウザの履歴に残りうる
- **採った案**: `POST /spots/initial-map-extent`（フォームの形式）。応答は `Cache-Control: no-store`。ログと例外のメッセージに現在地を入れない

#### 判断: 打ち切りと操作による取り消しは「現在地を取得するまで」に限る
- **背景**: 要件 9.5、9.7 は「現在地を取得できなかった」「現在地を取得する前に操作した」を条件にしている
- **採った案**: 現在地を取得した後（サーバーに問い合わせている間、通常は短い）は打ち切らず、答えを当てる。要件の文言に合わせ、状態を `locating` と `resolving` に分けた

### 設計の統合（design-synthesis）
- **一般化**: 「位置が決まっていない地図」は新規の画面と 0 件の一覧の2か所だけなので、`applyInitialMapExtent(map, element)` の1つの関数にまとめ、両方から呼ぶ。区域の判定は入力 port 1つ（`findInitialMapExtent`）にし、都道府県の名前などは返さない（今の要件は範囲だけを使う）
- **作るか、既存のものを使うか**: 点が多角形に入るかの判定は JTS などのライブラリを使わず、偶奇則（数十行）で作る。区域は 50 前後で精度の要求も低く、依存を増やすほどではない。データの簡略化と区域の割り当ては mapshaper（既存の道具）を使い、自前で作らない
- **単純化**: 都道府県の区域を DB に入れない（静的なデータで、更新はアプリの配布と同じ周期でよい）。ブラウザに境界データを送らない。都道府県の名前は画面に出さないので応答に含めない

### 使ったスキルと指針
- `kiro-spec-design` の軽い調査（design-discovery-light）、設計の統合（design-synthesis）、レビューの関門（design-review-gate）

### リスクと対策
- 海岸のすぐそばにいる利用者が、粗い海岸線のために海上と判定され、日本全体のまま開く — 要件 9.6 の振る舞いの範囲。苦情が出たら、海岸線から一定の距離の内なら最寄りの区域とみなす案か、N03 への差し替え（出力アダプタとデータの交換、要件 8.2 の改訂）を検討する
- Natural Earth の Admin 1 に 47 都道府県がそろわない、または名前やコードの属性が想定と違う — 境界データを作る最初のタスクで確かめ、違えば design を直す
- Playwright の Clock で時間を進めると、Leaflet の描画（`requestAnimationFrame`）に影響する — 実装時に確かめ、合わなければ `applyInitialMapExtent` の `timeoutMs` を短くしたテスト用のページの設定で代える
- 既存の E2E が、新規の画面の地図は日本全体で開くことを前提にしている — 既存の文脈は現在地を許可しないので `unavailable` になり、日本全体のまま。実装時に既存の E2E を全部通して確かめる

### 実装時に確かめること
- Natural Earth の最新の版と、日本の地物の属性（`iso_3166_2`、`name_ja` など）
- mapshaper の版と、区域の割り当て（`-each`）・結合（`-dissolve2`）・簡略化（`-simplify keep-shapes`）のコマンド
- headless の Chromium で、現在地の許可を与えないときに `PERMISSION_DENIED` がすぐ返ること

## 改訂: 海側の方位を複数持つ・増減のボタン（要件 2.6、2.9、2.11〜2.14、3.3〜3.17、4.1、4.3、5.1、7.1。2026-12-25 の Existing Spec Updates）

### 概要
- **種類**: 既存の機能の拡張（軽い調査）。新しいライブラリは入れない
- **範囲**: 釣り場の方位を 1 つの値から 1〜4 つの並びにする。DB の列、ドメイン、公開 API の `SpotView`、フォーム、一覧、地図の JavaScript に及ぶ
- **主な結論**:
  1. 方位は `spot` テーブルの `smallint[]` の列に持つ。Hibernate 7 は `short[]` を SQL の配列に対応付ける（子テーブルにしない）
  2. 無停止のデプロイ（deployment.md、ADR-0016）のため、列の追加 → コードの切り替え → 古い列の削除に分ける。この改訂は前の 2 段まで。古い列の削除は後の作業にする
  3. `SpotView` を変えると spot-comparison がコンパイルできなくなる。移行の間だけ、古い形の構築子と `seawardBearingDeg()` を `SpotView` に残す

### 調べたこと

#### 既存のコードで方位に触れる場所
- spots: `SeawardBearing`、`Spot`、`SpotView`、`SpotDraft`、`SpotForm`、`SpotMapMarker`、`SpotJpaEntity`、`SpotPersistenceAdapter`、`form.html`、`list.html`、`spot-form-map.js`、`spot-list-map.js`、`i18n/spots.properties`、E2E（`data-arrow-deg`、`#seawardBearingDeg`）
- comparison: `SpotSourceAdapter`（`view.seawardBearingDeg()`）と、そのテスト（`new SpotView(..., int, ...)`）。採点の `ComparedSpot`、`WindRelationRule` は 1 つの方位を前提にしている
- **意味**: `SpotView` の正規の構築子とアクセサを変えると、comparison の本体とテストの両方が壊れる。spots の改訂だけでマージできる形にする必要がある

#### Hibernate 7.4 の配列の対応付け
- 基本型の配列（`short[]` など。`byte[]`、`char[]` を除く）は、既定で `SqlTypes.ARRAY` に対応付く。PostgreSQL では `smallint[]` になる（Hibernate ORM のユーザーガイド「Mapping basic arrays」。Context7 で 7.4 の文書を確認）
- **意味**: `@ElementCollection` と子テーブルにせず、1 つの集約を 1 行に保てる。`ddl-auto=validate` が配列の列を照合できるかは、永続化のテスト（Testcontainers）で確かめる

#### 無停止のデプロイと列の変更
- deployment.md: 更新中は新旧のタスクが同時に動くので、スキーマの変更は旧バージョンでも動く形にする（列の追加 → コードの切り替え → 古い列の削除）
- 旧バージョンは `seaward_bearing_deg` だけを読み書きする。新しい列を NOT NULL にすると、旧バージョンの INSERT が失敗する。BEFORE のトリガーで新しい列を埋めれば、NOT NULL の検査はトリガーの後なので通る（PostgreSQL の制約はトリガーの後に検査される）

#### フォームの複数の値の受け取り
- 入力欄の名前を `seawardBearingsDeg[0]`、`seawardBearingsDeg[1]` のように添字付きにすると、Spring のデータバインドは要素ごとに型の不一致を記録する（フィールド名 `seawardBearingsDeg[1]`）。文言のキーは添字を除いた `typeMismatch.spotForm.seawardBearingsDeg` でも引ける
- 同じ名前を繰り返す形（添字なし）では、1 つでも整数でない値があるとリスト全体が型の不一致になり、どの方位が誤りかを示せない（要件 2.6「その方位の欄にエラー」を満たせない）
- Bean Validation の要素への制約（`List<@NotNull @Min @Max Integer>`）は、違反の場所を `seawardBearingsDeg[1]` として返す

### 設計判断

#### 判断: 方位は `spot` の配列の列に持ち、子テーブルにしない
- **背景**: 1 つの釣り場が 1〜4 つの方位を持つ
- **検討した案**:
  1. `smallint[]` の列 — 1 行で完結し、集約の読み書きが今と同じ
  2. 子テーブル `spot_seaward_bearing`（`@ElementCollection`）— 正規化されるが、読み出しの結合と、JPA の集合の差分の書き込みが増える
- **採用**: 案 1
- **理由**: 方位は釣り場の外から参照されず、最大 4 つで、方位だけを検索することもない。件数の検査（1〜4）と範囲（0〜359）は CHECK 制約で守れる
- **トレードオフ**: 重複がないことは DB では守らない（ドメインで守る）

#### 判断: 列の変更を「追加と切り替え」と「古い列の削除」に分け、この改訂では前者だけを行う
- **背景**: 更新中は旧バージョンのタスクも同じ DB を読み書きする（deployment.md）
- **採用**:
  - この改訂（V5）: `seaward_bearings_deg smallint[]` を足し、既存の行を `ARRAY[seaward_bearing_deg]` で埋める（要件 3.17）。新しいコードは新しい列を読み、両方の列に書く（古い列には最も小さい方位）
  - 旧バージョンの書き込みに備えて、BEFORE INSERT OR UPDATE のトリガーで、古い列だけが変わったときに新しい列を `ARRAY[古い列]` にそろえる
  - 後の作業: トリガーと古い列を消す。spot-comparison の改訂の後に、`SpotView` の移行用の構築子とアクセサと一緒に消す
- **理由**: 基幹の規模でもそのまま使える、拡張と縮小の手順にそろえる
- **トレードオフ**: 移行の間はトリガーが DB にある。旧バージョンが方位を 2 つ以上持つ釣り場の方位を書き換えると、その釣り場の方位は 1 つになる（更新の数分の間だけ起こりうる）

#### 判断: `SpotView` は方位の並びに変え、移行の間だけ古い形も残す
- **背景**: `SpotView` は `spots::query` で spot-comparison に渡している。正規の構築子を変えると comparison の本体とテストのコンパイルが壊れる
- **検討した案**:
  1. 移行用に、古い形の構築子（方位が `int`）とアクセサ `seawardBearingDeg()`（最も小さい方位）を残す
  2. spots の改訂の中で comparison の出力アダプタとテストも直す
  3. spots と comparison の改訂を 1 つのプルリクエストにまとめる
- **採用**: 案 1
- **理由**: 案 2 は spots の作業が comparison の境界を越える。案 3 は 2 つの spec の作業を混ぜる（tickets.md）。案 1 なら spot-comparison は自分の改訂で新しい形に移れる
- **トレードオフ**: 移行の間、比較は最も小さい方位だけで採点する（spot-comparison の改訂までの暫定）。`@Deprecated` は付けない（`-Xlint:all` と `-Werror` で comparison のビルドが落ちるため）。Javadoc と再検証の項目で消す時期を示す

#### 判断: 方位の入力欄は添字付きの名前にし、JavaScript が追加・削除のたびに添字を振り直す
- **背景**: 要件 2.6 は、誤りのある方位の欄にエラーを出す
- **採用**: `seawardBearingsDeg[i]`（i は 0 から連続）。件数（2.11、2.12）と重複（2.13）の誤りはリスト全体のエラー（フィールド `seawardBearingsDeg`）として、方位のまとまりの先頭に出す
- **理由**: 要素ごとの型の不一致と範囲の誤りを、その欄の横に出せる

#### 判断: 件数と重複は、構造上の制約としてドメインで常に守る
- **背景**: 業務ルール（登録・編集だけで検査）と構造上の制約（復元でも検査）を分けている（既存の判断）
- **採用**: `SeawardBearings` が、1〜4 つ、重複なし、値の小さい順を常に守る。DB の CHECK も件数と範囲を守る
- **理由**: 方位の数と重複は、他機能が前提にする形そのもの（spot-comparison が方位ごとに採点する）。後で上限を広げても読み出しは失敗しない

#### 判断: 増減の幅（5°・45°）は JavaScript の定数、既定の方位（180°）は公開 API の定数にする
- **採用**: `SpotConstraints.DEFAULT_BEARING_DEG = 180` を新規のフォーム（3.7）で使い、地図の要素の `data-default-bearing-deg` で JavaScript に渡す（3.8、3.14）。増減の幅は画面の操作なので JavaScript だけに置く
- **理由**: 180 はサーバーとブラウザの両方で使うので 1 か所で決める。増減の幅はブラウザでしか使わない

### 設計の統合（design-synthesis）
- **一般化**: 方位の「追加」「増減」「地図で指定」は、どれも「ある 1 つの方位の欄の値を変え、その矢印を描き直す」操作。欄の管理（追加・削除・増減・添字の振り直し）を `bearing-inputs.js` にまとめ、地図（`spot-form-map.js`）は「欄の値が変わった」ことだけを受けて矢印を描き直す
- **作るか、使うか**: 増減の計算と一周させる処理は数行の純粋関数なので作る（`geo.js` の `stepBearingDeg`）。重複の検査は Bean Validation の標準の制約にないので、`MaxCodePoints` と同じ形の小さな制約注釈を作る
- **単純化**: 矢印ごとの見分け（番号や色）は要件にないので作らない。子テーブルや方位の順番の保存（入力した順）も作らない

### 使ったスキルと指針
- スキルの指定はなかった。設計の規則（`kiro-spec-design` の rules）と、steering の deployment.md（無停止のデプロイとマイグレーション）、naming.md（単位の接尾辞）、tickets.md（作業を混ぜない）に従った

### リスクと対策
- **`ddl-auto=validate` が配列の列を照合できない** — 永続化のテストで最初に確かめる。照合できなければ `@JdbcTypeCode(SqlTypes.ARRAY)` か `columnDefinition` で型を明示する
- **マイグレーションの番号が marine-conditions の改訂とぶつかる** — 番号は実装のときに、先にマージされたものの次にする
- **トリガーを消し忘れる** — 再検証の項目と、spot-comparison の改訂の後の作業として残す
- **移行の間、比較は最も小さい方位で採点する** — spot-comparison の改訂で解消する。それまでの間に複数の方位を登録しても、比較の表示が壊れることはない

### 実装時に確かめること
- 空の入力欄（`""`）が `Integer` の要素で `null` になり、`@NotNull` の文言が出ること
- 添字付きの欄の拒否値が、検証エラーの再表示で欄に戻ること（`th:field="*{seawardBearingsDeg[__${i}__]}"`）
- 古いバージョンの行の書き込み（新しい列を含まない INSERT と、古い列だけの UPDATE）で、トリガーが新しい列をそろえること
