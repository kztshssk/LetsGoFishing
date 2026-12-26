# 技術設計書: spot-registry

## 概要

**目的**: 釣り場レジストリは、自分と少人数の釣り仲間に、1〜3日先の釣行先を比較する起点となる「候補釣り場」の一覧を提供する。釣り場はサーバーに保存し、同じサーバーを見る全員が同じ一覧を共有する。

**利用者**: 利用者は PC のブラウザで、地図をクリックして釣り場を登録し、海側の方位を地図で指定し、一覧と地図で候補を確かめる。後続の機能（marine-conditions、spot-comparison）の開発者は、公開 API の入力 port から釣り場の一覧と属性を読み取る。

**影響**: コードのない状態から、アプリの骨格（Gradle、Spring Boot、DB の初期化、共通レイアウト、出典表示、エラーの扱い、規約の検査）を作る。後続の機能はこの骨格の上に、自分のモジュールを足すだけで画面を追加できる。

**改訂（#53、要件 9）**: 実装済みの spots に「地図の初期範囲」を足す。位置が決まっていない地図（位置が未指定の新規登録画面、釣り場が0件の一覧画面）を、ブラウザの現在地が属する都道府県の区域の全体が収まる範囲で開く。都道府県の判定には Natural Earth の境界データ（パブリックドメイン）をアプリに同梱し、サーバーで判定する。現在地は外部のサービスに送らない。既存の公開 API（`spots::query`）、DB、共通レイアウトは変えない。

**改訂（2026-12-25、海側の方位を複数持つ）**: 釣り場の海側の方位を 1 つの値から 1〜4 つの並び（値の小さい順）にする。入力画面では方位を追加・削除でき、方位ごとに増減のボタン（±5°・±45°）と地図での指定を置き、地図には方位ごとに矢印を描く。DB は配列の列を足して既存の方位を引き継ぐ（無停止のデプロイのため、古い列の削除は後の作業に分ける）。公開 API の `SpotView` は方位の並びを返す形に変え、spot-comparison が新しい形に移るまでの間だけ古い形の構築子とアクセサを残す。本文では、この改訂で足した・変えた箇所に「（方位）」と書く。

### 目標
- 釣り場の登録・編集・削除・一覧・地図表示を、要件 1〜6 のとおりに提供する
- 他のモジュールに、保存方法に依存しない読み取りの入力 port（`FindSpotsUseCase`）を提供する（要件 7）
- すべての画面で使う共通レイアウト、出典表示、エラーの見せ方、DB の初期化、規約の検査を用意する（要件 8 と steering）
- 位置が決まっていない地図を、現在地の都道府県の区域の全体が収まる範囲で開く。現在地を使えないときは日本全体のまま（要件 9）
- （方位）釣り場に海側の方位を 1〜4 つ持たせ、追加・削除・増減のボタン・地図での指定で入力できるようにする。既存の釣り場の方位を引き継ぐ（要件 2.11〜2.14、3.6〜3.17）

### 対象外
- 釣り場の自動列挙、写真、釣果の記録、利用者ごとの権限と認証
- 現在地の都道府県による釣り場の絞り込み、車での所要時間による範囲、現在地や都道府県の保存、釣り場への都道府県の属性の追加、スマートフォン向けの最適化（要件 9 の対象外）
- 気象・潮汐データの取得、潮位観測地点コードの実在の確認、最寄りの観測地点の選択（marine-conditions が担当）
- スコアの算出と比較の表示（spot-comparison が担当）
- AWS のインフラ（CDK）と CI/CD のワークフロー。アプリ側の設定（ヘルスチェック、終了処理、相対リダイレクト、構造化ログ）だけをこの spec で用意する
- 同時に編集したときの競合の検出（後勝ちにする）
- （方位）足場・柵の有無・風裏などの属性、釣り場の延びる向きから両側の方位を自動で決める入力、方位の日本語名（南など）の表示、矢印ごとの見分け（番号や色）
- （方位）方位ごとの採点と、どの方位を使うかの判断（spot-comparison が担当）
- （方位）移行の後片付け（古い列 `seaward_bearing_deg` とトリガーの削除、`SpotView` の移行用の構築子とアクセサ、`SpotDraft` の移行用の構築子の削除）。spot-comparison の改訂が本番に出た後の別の作業にする（チケット #64。下の「移行の段階」）

## 境界の約束

### この spec が持つもの
- **`spots` モジュール**: 釣り場の集約、その永続化（`spot` テーブル）、登録・編集・削除・一覧・地図の画面
- **公開 API**: `FindSpotsUseCase`、`ManageSpotsUseCase`、受け渡し用の `SpotView`、`SpotDraft`、`SpotId`、`SpotType`、`SpotConstraints`、業務例外（`SpotNotFoundException`、`DuplicateSpotNameException`）、`SpotStorageException`
  - このうち他のモジュールに渡すのは、名前付きインターフェース `spots::query`（`FindSpotsUseCase`、`SpotView`、`SpotId`、`SpotType`）だけ。書き込みの入力 port とその入力・例外は、`spots` の中の入力アダプタだけが使う
- **地図の初期範囲（#53）**: 入力 port `FindInitialMapExtentUseCase` と値 `MapExtent`（どちらも `spots::query` に含めない）、都道府県の区域の判定（`domain` の `PrefectureArea`、`GeoPolygon`）、境界データ（`src/main/resources/spots/prefecture-areas.geojson`）とその作り方（`tools/prefecture-areas/`）、現在地を受けて範囲を返す `POST /spots/initial-map-extent`、ブラウザで現在地を求めて地図を移す `initial-map-extent.js`
- **海側の方位の並び（方位）**: 値 `SeawardBearings`（1〜4 つ、重複なし、値の小さい順）、配列の列 `spot.seaward_bearings_deg` と移行のマイグレーション（`V5__add_spot_seaward_bearings.sql`、トリガーを含む）、方位の欄の管理（`bearing-inputs.js`）、増減の計算（`geo.js` の `stepBearingDeg`）、重複の検査の制約注釈（`DistinctElements`）
- **`core` モジュール（共有の土台）**: 起動クラス、共通レイアウトとフッター（出典表示）、ナビゲーションの登録口、`/` のリダイレクト、404 と 5xx の画面、想定外の例外の共通ハンドラ、要求 ID のフィルタ、htmx の共通設定、地図の共通部品（`base-map.js`）、共有の値（`Coordinates`、`BusinessException`、`AppTime`）、`Clock` の Bean
- **プロジェクトの土台**: Gradle の構成、Spotless のルール、Flyway の初期化、ローカルの PostgreSQL（Docker Compose）、Spring のプロファイル（`local`、`prod`）、規約の検査のテスト（Spring Modulith、ArchUnit）、Testcontainers の共通設定、E2E テストのタスク

### 対象外
- 外部 API の取得とキャッシュ、観測地点コードの実在の確認（marine-conditions）
- 比較対象の釣り場をどう並べ、どう採点するか（spot-comparison）。`spots` は比較対象フラグを保存して返すだけ
- `core` に機能固有の画面やロジックを置くこと。`core` に置いてよいのは、素の共有の値、画面の骨格、横断的なフィルタとハンドラ、地図の共通部品だけ
- インフラのコードと CI/CD のワークフロー（別の作業で扱う）
- 地図の初期範囲を、比較画面など spots の外の地図に当てること。都道府県の区域を他のモジュールに公開すること（必要になったら公開 API の変更として扱う）
- 現在地と都道府県の保存とログへの出力（要件 9.9）
- （方位）複数の方位をどう採点に使うか（spot-comparison）。spots は値の小さい順に並べて渡すだけで、順番に「主な方位」などの意味を持たせない
- （方位）comparison のコードの変更。移行用の構築子とアクセサがあるので、comparison はこの改訂の後も変えずに動く

### 許可する依存
- `spots` → `core`（`@ApplicationModule(allowedDependencies = "core")`）
- `core` → なし（機能モジュールに依存しない）
- 後続のモジュール → `spots::query` だけ（例: spot-comparison の `package-info.java` は `allowedDependencies = {"core", "spots::query"}`）。`ManageSpotsUseCase` などへの依存は Spring Modulith の `verify()` で違反になる
  - ただし Spring Modulith 2.1 では、名前付きでない直下の型（`ManageSpotsUseCase` など）は「名前なしのインターフェース」として公開されたまま残る（タスク 3.1 で確認）。`allowedDependencies` を宣言しないモジュールや `"spots"` と宣言したモジュールからは、書き込み側にも依存できてしまう
  - そのため `ModularityTest` で、`core` 以外のすべてのモジュールが `allowedDependencies` を明示していること、`spots` への依存を宣言するなら `spots::query` だけであることを確かめる
- `spots` の `domain` と `application` → 公開 API、`core` の素の値、JDK、SLF4J、JSpecify、`jakarta.transaction.Transactional`、jMolecules の注釈
- `spots` のアダプタ → Spring、JPA、Thymeleaf、Jackson
- ブラウザ → 同じオリジンの WebJars（htmx、Leaflet）と、OSM のタイルサーバー（`tile.openstreetmap.org`）
- ブラウザ → Geolocation API（`navigator.geolocation`）。現在地はこのアプリのサーバー（同じオリジン）にだけ送り、逆ジオコーダなどの外部のサービスには送らない
- `spots` の境界データの出力アダプタ → クラスパスの資源と Jackson。実行時に外部へ取りに行かない
- 境界データを作る手順（`tools/prefecture-areas/`）→ Natural Earth の配布ファイルと mapshaper（Node.js）。開発者が手で実行するときだけ使い、Gradle のビルドとアプリの実行には入れない

### 再検証が必要になる変更
- `SpotView`、`SpotType` の識別子（`breakwater` など）、`SpotId` の形、並び順（名前順）、観測地点コードの「なし」の表し方（`null`）を変えるとき — marine-conditions と spot-comparison
- `FindSpotsUseCase` のメソッドや、名前付きインターフェース `spots::query` に含める型を変えるとき — spot-comparison の出力アダプタと `allowedDependencies`
- 共通レイアウトのフラグメントの引数、`NavigationItem`、htmx の共通設定、エラーの部分 HTML の形を変えるとき — 画面を持つすべての後続の機能
- `core` の共有の値（`Coordinates`、`BusinessException`、`AppTime`）を変えるとき — すべてのモジュール
- 規約の検査のテスト（Modulith、ArchUnit のルール）を変えるとき — すべてのモジュール
- アーキテクチャの図の生成（`./gradlew architectureDocs`、出力先 `docs/architecture/generated/`）を変えるとき — すべてのモジュールと deployment（CI の差分の確認。ADR-0018）
- 静的ファイルのパス（`/css`、`/js`、`/webjars`）を変えるとき — deployment（CloudFront のキャッシュの対象）
- E2E テストのタスク（`./gradlew e2eTest`）の名前や前提（ブラウザ、Docker）を変えるとき — deployment（CI のプルリクエストの手順。ADR-0017）
- 応答のヘッダーに `Permissions-Policy` を足すとき（CloudFront の応答ヘッダーのポリシーを含む）— spots。`geolocation=(self)` を許さないと、地図の初期範囲は常に日本全体になる
- 本番の配信が HTTPS でなくなるとき — spots。Geolocation API は安全なコンテキスト（HTTPS か localhost）でしか動かない
- 境界データを作り直すとき（Natural Earth の版、簡略化の度合い、区域の分け方）— spots の判定のテストと E2E の現在地の座標
- （方位）`SpotView#seawardBearingsDeg` の形（件数 1〜4、値の小さい順、重複なし）を変えるとき — spot-comparison（方位ごとの採点）
- （方位）`SpotView` の移行用の構築子と `seawardBearingDeg()` を消すとき — spot-comparison が `seawardBearingsDeg()` に移り終えていること（移行の後片付けの前提）
- （方位）古い列 `seaward_bearing_deg` とトリガーを消すとき — この改訂のコードが本番で動き、旧バージョンのタスクが残っていないこと
- （方位）マイグレーションの番号 — 同じ時期に改訂する marine-conditions もマイグレーションを足すと番号がぶつかる。先にマージされたものの次の番号にする

## アーキテクチャ

### アーキテクチャの方式と境界

```mermaid
graph TB
    Browser[Browser htmx Leaflet]
    OSM[OSM tile server]

    subgraph core
        Layout[Common layout and footer]
        Nav[NavigationRegistry]
        Errors[GlobalExceptionHandler and error pages]
        ReqId[RequestIdFilter]
        BaseMap[base-map js]
    end

    subgraph spots
        subgraph adapter_in_web
            ListCtl[SpotListController]
            FormCtl[SpotFormController]
        end
        subgraph public_api
            FindUC[FindSpotsUseCase]
            ManageUC[ManageSpotsUseCase]
        end
        subgraph application
            FindSvc[FindSpotsService]
            ManageSvc[ManageSpotsService]
            Repo[SpotRepository port]
        end
        Domain[domain Spot and value objects]
        subgraph adapter_out_persistence
            PersistAd[SpotPersistenceAdapter]
        end
    end

    DB[(PostgreSQL spot table)]
    Downstream[marine-conditions and spot-comparison]

    subgraph initial_extent [spots initial map extent]
        ExtentCtl[InitialMapExtentController]
        ExtentUC[FindInitialMapExtentUseCase]
        ExtentSvc[FindInitialMapExtentService]
        AreaPort[PrefectureAreaSource port]
        AreaDomain[PrefectureArea and GeoPolygon]
        AreaAd[GeoJsonPrefectureAreaSource]
    end
    AreaData[(prefecture-areas geojson on classpath)]

    Browser --> ListCtl
    Browser --> FormCtl
    Browser --> OSM
    Browser --> ExtentCtl
    ExtentCtl --> ExtentUC
    ExtentSvc -.-> ExtentUC
    ExtentSvc --> AreaDomain
    ExtentSvc --> AreaPort
    AreaAd -.-> AreaPort
    AreaAd --> AreaData
    ListCtl --> FindUC
    ListCtl --> ManageUC
    FormCtl --> ManageUC
    FormCtl --> FindUC
    FindSvc -.-> FindUC
    ManageSvc -.-> ManageUC
    FindSvc --> Domain
    ManageSvc --> Domain
    FindSvc --> Repo
    ManageSvc --> Repo
    PersistAd -.-> Repo
    PersistAd --> DB
    Downstream --> FindUC
    ListCtl --> Layout
    FormCtl --> Layout
    Layout --> Nav
```

- **方式**: 機能モジュール × ヘキサゴナル（steering の architecture.md のとおり）。点線は「実装する」。`initial_extent` の枠は説明のためのまとまりで、各部品は spots の公開 API・`domain`・`application`・`adapter` の各層に置く（下の「ファイル構成の計画」）
- **境界**: 他のモジュールから使えるのは `spots` の直下（公開 API）のうち、名前付きインターフェース `spots::query` に含めた読み取りの型だけ。`core` は開いたモジュール（`@ApplicationModule(type = Type.OPEN)`）にし、サブパッケージ（`core.web` など）も参照できるようにする
- **依存の向き**（左にあるものだけに依存してよい）:
  `core の値` → `spots の公開 API` → `domain` → `application` → `adapter`（in / out） → `config`
- **steering との整合**: ドメインとユースケースは素の Java。ユースケースの実装は `config` で `@Bean` として生成する。JPA のエンティティは永続化アダプタの外に出さない

### 技術スタック

| 層 | 採用するもの / 版 | この機能での役割 | 備考 |
|---|---|---|---|
| 画面 | Thymeleaf（Spring Boot 管理）、htmx 2.0.x、Leaflet 1.9.4 | ページと部分 HTML、比較対象フラグの切り替えと削除、地図の操作 | htmx と Leaflet は WebJars で配る（`webjars-locator-lite`） |
| サーバー | Java 25、Spring Boot 4.1.x（Spring MVC）、Spring Modulith 2.1.x | 画面、ユースケース、モジュールの境界 | Boot 4.2 は Modulith 2.2 の GA を待って上げる |
| 検証 | Bean Validation（Hibernate Validator） | フォームの入力の検証 | 文言は `i18n/*.properties` |
| データ | PostgreSQL 17、Spring Data JPA、Flyway | `spot` テーブル、マイグレーション | `ddl-auto=validate`、`open-in-view=false` |
| 規約の検査 | Spring Modulith（test）、ArchUnit、jMolecules（hexagonal、archunit） | モジュールの依存とヘキサゴナルの向きの検査 | |
| テスト | JUnit 5、AssertJ、Testcontainers 2.x（PostgreSQL）、Playwright for Java | 単体、永続化、Web、E2E | E2E は `./gradlew e2eTest` で別に実行する |
| ビルド | Gradle 9（Kotlin DSL、Wrapper）、Spotless（palantir-java-format） | ビルドとフォーマット | |
| アーキテクチャの図 | Spring Modulith の `Documenter`、PlantUML（SVG への変換） | モジュール間の依存の図と Canvas をコードから生成する | `./gradlew architectureDocs`。ADR-0018 |
| 実行環境 | Spring Boot Actuator、Docker Compose（ローカル） | ヘルスチェック、ローカルの PostgreSQL の起動 | |
| 境界データ（#53） | Natural Earth 1:10m Admin 1 – States, Provinces（v5.1.1。配布物の VERSION.txt で確かめる）、mapshaper（データの作成時だけ） | 都道府県の区域の多角形 | パブリックドメインなので出典の表示は要らない（要件 8.2 を変えない）。GeoJSON にしてクラスパスに同梱する |
| 現在地（#53） | ブラウザの Geolocation API | 地図の初期範囲を決める現在地 | 安全なコンテキスト（HTTPS、localhost）だけで動く |

版の選定の理由は `research.md` を参照する。

## ファイル構成の計画

ベースパッケージは `com.letsgofishing` とする。Java のパスは `src/main/java/com/letsgofishing/` からの相対で示す。

### ディレクトリ構成

```
（リポジトリのルート）
├── settings.gradle.kts            # プロジェクト名
├── build.gradle.kts               # 依存、Java 25 の toolchain、Spotless、e2eTest のソースセットとタスク
├── gradle/wrapper/                # Gradle Wrapper
├── gradlew, gradlew.bat
├── .gitattributes                 # gradlew は LF、*.bat は CRLF に固定する
├── compose.yaml                   # ローカルの PostgreSQL 17（名前付きボリュームでデータを残す）
└── docs/architecture/generated/   # Documenter の出力（.puml、.adoc）と変換した SVG。手で編集しない

src/main/java/com/letsgofishing/
├── LetsGoFishingApplication.java    # 起動クラス（@SpringBootApplication）
├── core/
│   ├── package-info.java          # @ApplicationModule(type = OPEN)
│   ├── AppTime.java               # 時刻の基準（Asia/Tokyo の ZoneId）
│   ├── BusinessException.java     # 業務例外の基底（エラーコード付き）
│   ├── Coordinates.java           # 緯度・経度の値（地球上の範囲だけを守る）
│   ├── config/
│   │   ├── CoreConfig.java        # Clock、NavigationRegistry、RequestIdFilter の Bean
│   │   └── LetsGoFishingWebProperties.java # letsgofishing.web.*（トップページの遷移先）
│   └── web/
│       ├── NavigationItem.java    # ヘッダーのリンク（表示名、パス、並び順）
│       ├── NavigationRegistry.java # NavigationItem の Bean を集めて並べる
│       ├── HomeController.java    # GET / → トップページの遷移先へリダイレクト
│       ├── RequestIdFilter.java   # 要求 ID を MDC と要求の属性に入れる
│       └── GlobalExceptionHandler.java # 想定外の例外 → 5xx の画面か部分 HTML、ERROR ログ
└── spots/
    ├── package-info.java          # @ApplicationModule(allowedDependencies = "core")
    ├── FindSpotsUseCase.java      # 読み取りの入力 port（@PrimaryPort、@NamedInterface("query")）
    ├── ManageSpotsUseCase.java    # 書き込みの入力 port（@PrimaryPort）
    ├── SpotView.java              # 読み取り結果の record（@NamedInterface("query")）
    ├── SpotDraft.java             # 登録・編集の入力の record
    ├── SpotId.java                # 識別子（UUID、@NamedInterface("query")）
    ├── SpotType.java              # 種別の列挙（識別子と日本語の表記、@NamedInterface("query")）
    ├── SpotConstraints.java       # 入力の上限・範囲・形式の定数
    ├── SpotNotFoundException.java # 業務例外 spots.not-found
    ├── DuplicateSpotNameException.java # 業務例外 spots.duplicate-name
    ├── SpotStorageException.java  # 保存先の障害（非検査例外、業務例外ではない）
    ├── domain/
    │   ├── Spot.java              # 集約（record）。登録・編集の業務ルール、復元、SpotView への変換
    │   ├── SpotName.java          # 前後の空白（全角を含む）を除いた名前
    │   ├── SeawardBearing.java    # 海側の方位 0〜359 の整数度
    │   ├── TideStationCode.java   # 英数字 2 文字、英大文字に揃える
    │   └── SpotOrder.java         # 名前順の比較関数（日本語の Collator、同順位は識別子）
    ├── application/
    │   ├── SpotRepository.java    # 出力 port（@SecondaryPort）
    │   ├── FindSpotsService.java  # FindSpotsUseCase の実装
    │   └── ManageSpotsService.java # ManageSpotsUseCase の実装（@Transactional）
    ├── adapter/
    │   ├── in/web/
    │   │   ├── package-info.java  # @PrimaryAdapter
    │   │   ├── SpotListController.java # 一覧、比較対象の切り替え、削除
    │   │   ├── SpotFormController.java # 新規・編集のフォームと保存
    │   │   ├── SpotForm.java      # フォームの値と Bean Validation の注釈
    │   │   ├── MaxCodePoints.java # コードポイントで数える文字数の制約注釈と検証器
    │   │   ├── SpotMapMarker.java # 地図に渡す JSON の要素（record）
    │   │   ├── SpotNotice.java    # 一覧に出す告知の種類（deleted、not-found）
    │   │   └── SpotWebExceptionHandler.java # spots の業務例外 → 404 の画面か部分 HTML
    │   └── out/persistence/
    │       ├── package-info.java  # @SecondaryAdapter
    │       ├── SpotJpaEntity.java # spot テーブルの JPA エンティティ
    │       ├── SpotJpaRepository.java # Spring Data のリポジトリ
    │       └── SpotPersistenceAdapter.java # SpotRepository の実装、例外の変換
    └── config/
        └── SpotsConfig.java       # ユースケースの Bean、NavigationItem の登録（永続化アダプタは @Component で自身が Bean になり、ここでは SpotRepository として受け取る）

src/main/resources/
├── application.yml                # 共通の設定（下の「設定」を参照）
├── application-local.yml          # ローカル: Docker Compose、人が読むログ
├── application-prod.yml           # 本番: 環境変数の DB 接続、JSON のログ
├── db/migration/V1__create_spot.sql
├── i18n/core.properties           # 共通の文言（ナビ、エラー画面、通信の失敗）
├── i18n/spots.properties          # spots の文言（検証エラー、告知、ラベル）
├── templates/
│   ├── layout.html                # 共通レイアウト layout(title, content, scripts)。ヘッダー、フッター（出典）
│   ├── fragments/error-panel.html # htmx 用のエラーの部分 HTML
│   ├── error/404.html             # 存在しない画面（共通レイアウトの中）
│   ├── error/5xx.html             # 想定外の失敗（要求 ID だけを出す）
│   └── spots/
│       ├── list.html              # 一覧と地図
│       ├── form.html              # 新規・編集の共通フォームと地図
│       ├── not-found.html         # 釣り場が見つからない
│       └── fragments/comparison-toggle.html # 比較対象フラグの部分 HTML
└── static/
    ├── css/app.css                # 共通のスタイル
    └── js/
        ├── core/htmx-setup.js     # responseHandling と通信の失敗の表示
        ├── core/base-map.js       # Leaflet の地図、OSM タイル、出典、日本全体の表示
        ├── spots/geo.js           # 方位の計算（純粋関数）
        ├── spots/spot-form-map.js # フォームの地図（位置、ドラッグ、矢印、方位の指定）
        └── spots/spot-list-map.js # 一覧の地図（マーカー、ポップアップ、全体の表示）

src/test/java/com/letsgofishing/
├── ModularityTest.java            # Spring Modulith の verify()、spots::query の構成
├── ArchitectureDocumentationTest.java # Documenter で図と Canvas を生成する（architectureDocs タスクだけで実行）
├── HexagonalArchitectureTest.java # jMolecules + ArchUnit の規約
├── TestcontainersConfiguration.java # PostgreSQL 17 のコンテナ（@ServiceConnection）
├── core/web/CommonLayoutTest.java # ヘッダー、フッター、404、/ のリダイレクト、5xx
└── spots/
    ├── domain/                    # SpotNameTest、SeawardBearingTest、TideStationCodeTest、SpotTest、SpotOrderTest
    ├── application/               # FindSpotsServiceTest、ManageSpotsServiceTest、InMemorySpotRepository（フェイク）
    ├── adapter/in/web/            # SpotFormControllerTest、SpotListControllerTest（@WebMvcTest）
    └── adapter/out/persistence/   # SpotPersistenceAdapterTest（Testcontainers）

src/e2eTest/java/com/letsgofishing/spots/
└── SpotRegistryE2ETest.java       # Playwright for Java。地図の操作と一覧の動き
```

### 地図の初期範囲で足すファイル（#53）

```
src/main/java/com/letsgofishing/spots/
├── FindInitialMapExtentUseCase.java # 入力 port（@PrimaryPort）。spots::query に含めない
├── MapExtent.java                 # 地図の範囲（南・西・北・東の度）の record
├── domain/
│   ├── GeoPolygon.java            # 多角形（外周と穴の環）。外接矩形と偶奇則で点を含むか判定する
│   └── PrefectureArea.java        # 都道府県の区域（コード、名前、分けた区域の名前、多角形）。含む判定と範囲
├── application/
│   ├── PrefectureAreaSource.java  # 出力 port（@SecondaryPort）。都道府県の区域をすべて返す
│   └── FindInitialMapExtentService.java # FindInitialMapExtentUseCase の実装。起動時に区域を1回読んで持つ
├── adapter/
│   ├── in/web/InitialMapExtentController.java # POST /spots/initial-map-extent → 200 の JSON か 204
│   ├── in/web/CurrentLocationForm.java # 現在地の緯度・経度と Bean Validation の注釈
│   └── out/boundary/
│       ├── package-info.java      # @SecondaryAdapter
│       └── GeoJsonPrefectureAreaSource.java # クラスパスの GeoJSON を Jackson で読み、PrefectureArea にする
└── config/SpotsConfig.java        # （変更）FindInitialMapExtentService の Bean を足す

src/main/resources/
├── spots/prefecture-areas.geojson # 都道府県の区域の多角形（tools/prefecture-areas で作る生成物。手で編集しない）
└── static/js/spots/initial-map-extent.js # 現在地を求め、サーバーに区域の範囲を問い、地図を移す

tools/prefecture-areas/
├── README.md                      # 入手元（Natural Earth の URL と版）、取得日、作り直す手順、区域の分け方
└── build.sh                       # mapshaper で日本の 47 都道府県を抜き出し、簡略化し、区域に分けて GeoJSON にする

src/test/java/com/letsgofishing/spots/
├── domain/                        # GeoPolygonTest、PrefectureAreaTest
├── application/                   # FindInitialMapExtentServiceTest（フェイクの PrefectureAreaSource）
├── adapter/in/web/                # InitialMapExtentControllerTest（@WebMvcTest）
└── adapter/out/boundary/          # GeoJsonPrefectureAreaSourceTest（同梱のデータを実際に読む）

src/e2eTest/java/com/letsgofishing/spots/
└── InitialMapExtentE2ETest.java   # 現在地を与えて地図の初期範囲を確かめる

docs/adr/0027-prefecture-boundaries-bundled.md # 都道府県の判定に Natural Earth を同梱し、サーバーで判定する判断
```

### 海側の方位を複数持つ改訂で足す・変えるファイル（方位）

```
src/main/java/com/letsgofishing/spots/
├── SpotView.java                  # （変更）seawardBearingsDeg（List<Integer>）。移行用の構築子と seawardBearingDeg() を残す
├── SpotDraft.java                 # （変更）seawardBearingsDeg（List<Integer>）
├── SpotConstraints.java           # （変更）BEARINGS_MIN_COUNT = 1、BEARINGS_MAX_COUNT = 4、DEFAULT_BEARING_DEG = 180 を足す
├── domain/
│   ├── SeawardBearings.java       # （新規）海側の方位の並び。1〜4 つ、重複なし、値の小さい順を守る
│   ├── SeawardBearing.java        # （変えない）1 つの方位 0〜359
│   └── Spot.java                  # （変更）seawardBearing → seawardBearings。restore は方位の並びを受け取る
├── adapter/in/web/
│   ├── SpotForm.java              # （変更）seawardBearingsDeg（List<Integer>）と件数・重複・要素の検証
│   ├── DistinctElements.java      # （新規）リストの要素に重複がないことの制約注釈と検証器（null の要素は数えない）
│   ├── SpotFormController.java    # （変更）既定の方位と上限の件数をモデルに入れる。画面から送れない方位の欄を例外にする
│   ├── MalformedBearingFieldException.java # （新規）画面から送れない形の方位の欄（添字が数でない、256 以上）
│   ├── SpotWebExceptionHandler.java # （変更）MalformedBearingFieldException を 400 にする
│   └── SpotMapMarker.java         # （変更）seawardBearingsDeg（List<Integer>）
└── adapter/out/persistence/
    ├── SpotJpaEntity.java         # （変更）seaward_bearings_deg（short[]）を足す。古い列 seaward_bearing_deg も書く
    └── SpotPersistenceAdapter.java # （変更）新しい列から復元し、両方の列に書く（古い列には最も小さい方位）

src/main/resources/
├── db/migration/V5__add_spot_seaward_bearings.sql # （新規）列の追加、既存の行の引き継ぎ、トリガー、NOT NULL と CHECK
├── i18n/spots.properties          # （変更）方位の追加・削除・増減のボタン、件数・重複のエラー、方位ごとの見出しの文言
├── templates/spots/form.html      # （変更）方位のまとまり（行の並び、行のひな形、追加のボタン、まとまりのエラー）
├── templates/spots/list.html      # （変更）方位を「90°・270°」の形で並べる
├── static/css/app.css             # （変更）方位の行（増減のボタンと入力欄の並び）
└── static/js/spots/
    ├── bearing-inputs.js          # （新規）方位の欄の管理（追加・削除・増減・添字の振り直し・ボタンの有効と無効）
    ├── geo.js                     # （変更）stepBearingDeg（増減して 0〜359 で一周させる純粋関数）を足す
    ├── spot-form-map.js           # （変更）方位ごとの矢印、方位ごとの地図での指定
    └── spot-list-map.js           # （変更）ポップアップに方位をすべて出す

src/test/java/com/letsgofishing/spots/
├── domain/                        # SeawardBearingsTest（新規）、SpotTest（変更）
├── SpotRecordsTest.java           # （変更）SpotView の方位の並びと移行用の構築子・アクセサ
├── adapter/in/web/                # SpotFormControllerTest、SpotListControllerTest（変更）、DistinctElementsTest（新規）
└── adapter/out/persistence/       # SpotPersistenceAdapterTest（変更）、SpotSeawardBearingsMigrationTest（新規。V4 の状態から V5 への引き継ぎとトリガー）

src/e2eTest/java/com/letsgofishing/spots/
├── SpotBearingsE2ETest.java       # （新規）方位の追加・削除・増減・地図での指定・矢印
├── SpotRegistrationE2ETest.java   # （変更）data-arrow-deg → data-arrow-degs、方位の欄の id
└── InitialMapExtentE2ETest.java   # （変更）方位の欄の id
```

- comparison のコード（`SpotSourceAdapter` とそのテスト）は変えない。移行用の構築子とアクセサで、今までどおりコンパイルでき、動く。comparison のテスト（`ComparisonApplicationIntegrationTest`、`ComparisonE2ETest`）は方位が 1 つの `SpotDraft` で釣り場を登録するので、`SpotDraft` にも移行用の構築子を残す
- `docs/glossary/spots.yaml` — 「海側の方位」のコード上の場所を変え、「海側の方位の並び」を足す（下の「用語集の差分（方位）」）。`./gradlew generateGlossaryDocs` で `spots.md` を生成し直す

### 変更するファイル
- `.gitignore` — Gradle の出力（`build/`、`.gradle/`）と Playwright の出力を無視する（既にあれば変更しない）
- （#53）`static/js/core/base-map.js` — 変えない。`showJapan` を `initial-map-extent.js` から使う
- （#53）`static/js/spots/spot-form-map.js` — 位置が未指定で、地図の要素に `data-locate-current="true"` があるときだけ `applyInitialMapExtent` を呼ぶ。それ以外は今までどおり（`showJapan` か釣り場の位置）
- （#53）`static/js/spots/spot-list-map.js` — 0件のときに `showJapan` の代わりに `applyInitialMapExtent` を呼ぶ。1件以上は変えない
- （#53）`templates/spots/form.html` — 地図の要素に `th:data-locate-current="${spotId == null}"` を足す（編集の画面では現在地を求めない、9.8）
- （#53）`config/SpotsConfig.java` — `FindInitialMapExtentService` の Bean
- （#53）`docs/glossary/spots.yaml` — 「地図の初期範囲」「都道府県の区域」「現在地」の英語名とコード上の場所（下の「用語集の差分」）。`./gradlew generateGlossaryDocs` で `spots.md` を生成し直す
- （#53）`.kiro/steering/tech.md` — 主な技術判断に「都道府県の判定は同梱した Natural Earth の境界データで行い、現在地を外部に送らない」を ADR-0027 へのリンクとともに足す
- （#53）`src/e2eTest/.../e2e/E2ETestBase.java` — 必要なら、現在地の許可と座標を与える文脈を作る補助を足す（既存のテストの文脈は現在地を許可しないまま）

### 実装で追加したファイル（実装後に同期）
上の計画に加えて、実装の中で次を足した。どれも計画の責務の範囲内で、境界は変えていない。
- **テンプレート**: `templates/spots/fragments/delete-button.html`（一覧と編集画面で共有する削除の操作）、`templates/error/4xx.html`（404 以外の要求の誤り）
- **テスト（src/test）**: `LetsGoFishingApplicationTest`、`core/web/ErrorPagesTest`（実サーバーでのエラー画面。MockMvc ではエラーの転送を再現できない）、`core/web/RequestIdFilterTest`、core の値と設定の単体テスト、`spots/` の公開 API の単体テスト、`spots/SpotsApplicationIntegrationTest`（アプリ全体の起動）、`SpotPersistenceAdapterFailureTest`（例外の変換）、`SpotPersistenceRestartTest`（再起動しても保持、8.6）
- **E2E（src/e2eTest）**: `e2e/E2ETestBase`（外部への要求の遮断とタイルのスタブ）と、流れごとに分けた `SpotRegistrationE2ETest`、`SpotListE2ETest`
- **ビルド**: `generateArchitectureDocs`・`architectureDocs`（PlantUML の専用の configuration）、`playwrightInstall`・`e2eTest`。e2e のソースのコンパイルは `check` に含める

## システムの流れ

### 登録と編集の保存

```mermaid
sequenceDiagram
    participant B as Browser
    participant C as SpotFormController
    participant M as ManageSpotsUseCase
    participant R as SpotRepository
    participant D as PostgreSQL

    B->>C: POST spots or spots id
    C->>C: Bean Validation
    alt 入力の誤りがある
        C->>M: isNameAvailable
        C-->>B: 422 フォームを入力値付きで再表示
    else 入力の誤りがない
        C->>M: register or revise
        M->>R: existsByName
        alt 名前が重複
            M-->>C: DuplicateSpotNameException
            C-->>B: 422 名前欄のエラー付きで再表示
        else 重複なし
            M->>R: save
            R->>D: insert or update and flush
            alt 一意制約の違反
                R-->>M: DuplicateSpotNameException
                M-->>C: DuplicateSpotNameException
                C-->>B: 422 名前欄のエラー付きで再表示
            else DB の障害
                R-->>C: SpotStorageException
                C-->>B: 503 保存できなかった旨と入力値付きで再表示
            else 成功
                C-->>B: 303 spots へリダイレクト
            end
        end
    end
```

- 編集で対象がすでに削除されていたときは、`ManageSpotsUseCase.revise` が `SpotNotFoundException` を投げ、`SpotWebExceptionHandler` が 404 の「見つかりません」画面を返す（5.4）
- 入力の誤りがあるときも重複を確かめるのは、エラーのある項目をすべて示すため（2.9）

### 地図による方位の指定（ブラウザの中）

```mermaid
stateDiagram-v2
    [*] --> NoPosition
    NoPosition --> Positioned: 地図をクリック
    Positioned --> Positioned: クリックかドラッグで位置を移す
    NoPosition --> NoPosition: 方位指定を選ぶと位置の指定を案内する
    Positioned --> PickingBearing: 方位指定を選ぶ
    PickingBearing --> Positioned: 地図をクリックして方位を反映する
    PickingBearing --> Positioned: もう一度選んで取り消す
```

- 方位指定のモードの間は、地図のクリックで位置を動かさない
- 方位の入力欄の値が 0〜359 の整数のときだけ矢印を描き、それ以外のときは矢印を消す（3.3）
- （方位）方位指定のモードは、どの方位の欄を指定するか（行）を持つ。地図のクリックはその欄にだけ書く（3.4）。別の行の「地図で方位を指定」を押すと、対象をその行に移す。指定中の行を削除すると、モードを抜ける。矢印は欄ごとに描き、値が正しくない欄の矢印だけを消す
- （方位）方位指定のモードは Esc では取り消さない。取り消しは同じ行のボタンをもう一度押す（案内の文にもそう書く）

### 方位の欄の操作（方位、ブラウザの中）

```mermaid
stateDiagram-v2
    [*] --> One: 新規は 180 の欄が 1 つ
    One --> Several: 追加して 2 つ
    Several --> Several: 追加か削除して 2 か 3 つ
    Several --> Four: 追加して 4 つ
    Four --> Several: 削除して 3 つ
    Several --> One: 削除して 1 つ
```

- ▼▲ などの記号のボタンは読み上げで意味が伝わらないので、行ごとに `aria-label` を付ける（例:「方位 2 を 5° 減らす」）。記号は見た目だけに使う
- 1 つのとき（`One`）は削除のボタンを無効にする（3.11）。4 つのとき（`Four`）は追加のボタンを無効にする（3.9）。追加した欄の値は 180 にする（3.8）
- 増減のボタン（▼▼ −45、▼ −5、▲ +5、▲▲ +45）は、欄の値が 0〜359 の整数ならそれを、そうでなければ 180 を起点に増減し、0〜359 で一周させる（3.13、3.14）。欄の値を書き換えたら矢印を描き直す
- 追加・削除のたびに、入力欄の名前を `seawardBearingsDeg[0]` から連続した添字に振り直す（送る値の順は画面の並び順）。数値の直接入力と地図での指定は今までどおり使える（3.15）
- JavaScript が動かないときも、サーバーが描いた欄（新規なら 180 の 1 つ）で保存できる。追加・削除・増減のボタンは JavaScript が有効にする（初期は `hidden`）
- 押したボタンが消えてフォーカスを失わないよう、追加の後は新しい欄に、削除の後は同じ位置の欄（末尾を消したときは新しい末尾の欄）にフォーカスを移す

### 移行の段階（方位、DB とデプロイ）

```mermaid
sequenceDiagram
    participant Old as 旧バージョンのタスク
    participant New as この改訂のタスク
    participant DB as spot テーブル

    Note over DB: V5 で seaward_bearings_deg を足し、既存の行を ARRAY[seaward_bearing_deg] で埋める
    New->>DB: 両方の列に書く（古い列には最も小さい方位）
    Old->>DB: 古い列だけを書く
    DB->>DB: トリガーが、古い列だけが変わった行の新しい列を ARRAY[古い列] にそろえる
    New->>DB: 新しい列だけを読む
    Note over Old,DB: 後の作業（spot-comparison の改訂の後）: トリガーと古い列を消す
```

- 更新中（新旧のタスクが同時に動く数分）に旧バージョンが方位を 2 つ以上持つ釣り場を編集すると、その釣り場の方位は旧バージョンが書いた 1 つになる。ほかの項目と同じ後勝ちの扱いとする
- 本番へのデプロイ（ADR-0026。手で行う）は、spot-comparison の改訂がそろってから行う。この改訂だけを先に出すと、spot-comparison の改訂までの間、複数の方位を持つ釣り場が最も小さい方位だけで採点される（例: 90°・270° の桟橋が 90° として採点される）。master へのマージは先に行ってよい（移行用の構築子とアクセサで comparison は今までどおり動く）
- 後片付け（古い列・トリガー・移行用の API の削除）はチケット #64 で行う

### 地図の初期範囲（#53、ブラウザとサーバー）

位置が未指定の新規登録画面と、釣り場が0件の一覧画面だけで動く（9.1、9.8）。

```mermaid
sequenceDiagram
    participant B as initial-map-extent js
    participant G as Geolocation API
    participant C as InitialMapExtentController
    participant U as FindInitialMapExtentUseCase

    B->>B: showJapan と状態 locating
    B->>G: getCurrentPosition
    B->>B: 10 秒のタイマーと地図の操作の監視を始める
    alt 10 秒が過ぎた
        B->>B: 状態 timed-out 日本全体のまま
    else 先に地図を操作した
        B->>B: 状態 cancelled 日本全体のまま
    else 許可されない か 取得できない
        G-->>B: error
        B->>B: 状態 unavailable 日本全体のまま
    else 現在地を取得した
        G-->>B: position
        B->>B: 状態 resolving
        B->>C: POST spots initial-map-extent latitude longitude
        C->>U: findInitialMapExtent
        alt 区域が決まった
            U-->>C: MapExtent
            C-->>B: 200 JSON south west north east
            B->>B: fitBounds と状態 applied
        else どの区域にも属さない
            U-->>C: empty
            C-->>B: 204
            B->>B: 状態 outside 日本全体のまま
        else 通信やサーバーの失敗
            C-->>B: 4xx 5xx
            B->>B: 状態 unavailable 日本全体のまま
        end
    end
```

- 状態は地図の要素の `data-initial-map-extent` に出す（`locating` → `resolving` → `applied` / `outside`、または `unavailable` / `timed-out` / `cancelled`）。E2E はこの属性で確かめる。現在地を求めない地図にはこの属性を付けない（9.8）
- 10 秒のタイマーは地図を表示した時点から数える（9.5）。Geolocation API の `timeout` は許可の確認の間を数えないので、自前のタイマーで打ち切る。打ち切った後に現在地が届いても無視する
- 「地図の操作」は、地図の要素の上での `pointerdown`、`wheel`、`keydown` とする（クリック、ドラッグ、拡大・縮小のボタンとホイール、キーボードの操作を含む。9.7）。`fitBounds` などプログラムによる移動では反応しない
- 現在地を取得した後（`resolving`）は、タイマーと操作の監視を止め、サーバーの答えを当てる。要件 9.5 と 9.7 は「現在地を取得する前」の条件なので、取得した後の操作では取り消さない
- どの終わり方でも、エラーの表示は出さず、ほかの操作を妨げない（9.4）。日本全体の表示は最初の `showJapan` のまま残る

## 要件のトレーサビリティ

| 要件 | 概要 | コンポーネント | インターフェース | 流れ |
|---|---|---|---|---|
| 1.1 | 地図クリックでマーカーと緯度・経度 | spot-form-map.js、base-map.js | フォームの `latitude`、`longitude` 欄 | 方位の指定 |
| 1.2 | ドラッグで緯度・経度を更新 | spot-form-map.js | 同上 | 方位の指定 |
| 1.3 | 保存して一覧を表示 | SpotFormController、ManageSpotsService | `ManageSpotsUseCase.register`、POST /spots | 登録と編集の保存 |
| 1.4 | 種別の3つの選択肢 | SpotType、form.html | `SpotType.values()` | – |
| 1.5 | 比較対象の初期値は有効 | SpotForm | `SpotForm.forNew()` | – |
| 1.6 | メモを保存 | Spot、SpotPersistenceAdapter | `SpotDraft.memo` | 登録と編集の保存 |
| 1.7 | 観測地点コードを英大文字で保存 | TideStationCode | `SpotDraft.tideStationCode` | 登録と編集の保存 |
| 1.8 | 保存の失敗でフォームを再表示 | SpotPersistenceAdapter、SpotFormController | `SpotStorageException` | 登録と編集の保存 |
| 2.1 | 名前の必須と 50 文字 | SpotForm、MaxCodePoints、SpotName | `SpotConstraints.NAME_MAX_LENGTH` | 登録と編集の保存 |
| 2.2 | 名前の重複 | ManageSpotsService、SpotPersistenceAdapter | `isNameAvailable`、`DuplicateSpotNameException` | 登録と編集の保存 |
| 2.3 | 位置の未指定 | SpotForm | `@NotNull` の緯度・経度 | 登録と編集の保存 |
| 2.4 | 日本周辺の範囲 | SpotForm、Spot | `SpotConstraints.LATITUDE_*`、`LONGITUDE_*` | 登録と編集の保存 |
| 2.5 | 種別の検証 | SpotForm | `@NotNull SpotType`、型の不一致 | 登録と編集の保存 |
| 2.6 | 方位ごとの整数 0〜359 | SpotForm、SeawardBearing、form.html | 要素の `@NotNull`・`@Min`・`@Max`、型の不一致（`seawardBearingsDeg[i]`） | 登録と編集の保存 |
| 2.7 | メモの 1000 文字 | SpotForm、MaxCodePoints、Spot | `SpotConstraints.MEMO_MAX_LENGTH` | 登録と編集の保存 |
| 2.8 | 観測地点コードの形式 | SpotForm、TideStationCode | `SpotConstraints.TIDE_STATION_CODE_PATTERN` | 登録と編集の保存 |
| 2.9 | 全エラーを示し入力値を保持 | SpotFormController、form.html、spot-form-map.js、bearing-inputs.js | 422 の再表示（すべての方位の欄と矢印） | 登録と編集の保存 |
| 2.10 | 観測地点の実在は確かめない | TideStationCode | 形式だけの検証 | – |
| 2.11 | 方位が 0 個 | SpotForm、SeawardBearings | `@NotEmpty`（`spots.bearings.required`） | 登録と編集の保存 |
| 2.12 | 方位が 5 つ以上 | SpotForm、SeawardBearings | `@Size(max = BEARINGS_MAX_COUNT)`（`spots.bearings.too-many`） | 登録と編集の保存 |
| 2.13 | 同じ値の方位 | SpotForm、DistinctElements、SeawardBearings | `@DistinctElements`（`spots.bearings.duplicate`） | 登録と編集の保存 |
| 2.14 | 近い値は受け付ける | DistinctElements、SeawardBearings | 等しい値だけを重複とする | – |
| 3.1 | 方位の定義 | SeawardBearing、geo.js | `seawardBearingDeg` | – |
| 3.2 | 方位の説明と例 | form.html、i18n/spots.properties | – | – |
| 3.3 | 方位ごとの矢印 | spot-form-map.js、bearing-inputs.js | 欄の値の変化の通知、`data-arrow-degs` | 方位の指定 |
| 3.4 | 地図のクリックで選んだ方位だけを算出 | spot-form-map.js、geo.js | `initialBearingDeg`、指定中の行 | 方位の指定 |
| 3.5 | 位置が未指定なら案内 | spot-form-map.js | – | 方位の指定 |
| 3.6 | 方位は 1〜4 つ | SeawardBearings、SpotConstraints | `BEARINGS_MIN_COUNT`、`BEARINGS_MAX_COUNT` | – |
| 3.7 | 新規は 180° の欄が 1 つ | SpotForm、SpotConstraints、form.html | `SpotForm.forNew()`、`DEFAULT_BEARING_DEG` | 方位の欄の操作 |
| 3.8 | 追加は 180° から | bearing-inputs.js、form.html | `data-default-bearing-deg`、行のひな形 | 方位の欄の操作 |
| 3.9 | 4 つなら追加できない | bearing-inputs.js | 追加のボタンの `disabled` | 方位の欄の操作 |
| 3.10 | 方位の削除と矢印の除去 | bearing-inputs.js、spot-form-map.js | 削除のボタン、欄の値の変化の通知 | 方位の欄の操作 |
| 3.11 | 1 つなら削除できない | bearing-inputs.js | 削除のボタンの `disabled` | 方位の欄の操作 |
| 3.12 | 増減のボタン | form.html、bearing-inputs.js | `data-bearing-step` | 方位の欄の操作 |
| 3.13 | 増減と一周 | geo.js、bearing-inputs.js | `stepBearingDeg` | 方位の欄の操作 |
| 3.14 | 空・不正なら 180 を起点 | geo.js | `stepBearingDeg` の既定値 | 方位の欄の操作 |
| 3.15 | 直接入力と地図での指定を残す | form.html、spot-form-map.js | 入力欄、方位指定のボタン | 方位の指定 |
| 3.16 | 値の小さい順 | SeawardBearings、SpotView | 生成時に並べる | – |
| 3.17 | 既存の方位の引き継ぎ | V5__add_spot_seaward_bearings.sql | `ARRAY[seaward_bearing_deg]`、トリガー | 移行の段階 |
| 4.1 | 名前順の一覧と各属性（方位はすべて） | SpotListController、FindSpotsService、SpotOrder、list.html | `FindSpotsUseCase.findAll`、`seawardBearingsDeg` | – |
| 4.2 | 全マーカーが収まる地図 | spot-list-map.js、SpotMapMarker | `data-spots` の JSON | – |
| 4.3 | マーカーのポップアップ（方位はすべて） | spot-list-map.js、SpotMapMarker | `SpotMapMarker.seawardBearingsDeg`、`editPath` | – |
| 4.4 | 0件のときの案内と地図の初期範囲 | list.html、spot-list-map.js、initial-map-extent.js | `applyInitialMapExtent` | 地図の初期範囲 |
| 4.5 | 比較対象フラグの切り替え | SpotListController、comparison-toggle.html | `ManageSpotsUseCase.changeComparisonTarget`、PUT /spots/{id}/comparison-target | – |
| 4.6 | 他の利用者の変更が見える | SpotPersistenceAdapter、PostgreSQL | 要求ごとに DB から読む | – |
| 5.1 | 現在の値のフォームと地図（すべての方位の欄と矢印） | SpotFormController、SpotForm、form.html、spot-form-map.js | GET /spots/{id}/edit、`SpotForm.from` | – |
| 5.2 | 編集の検証と保存 | SpotFormController、ManageSpotsService | `ManageSpotsUseCase.revise` | 登録と編集の保存 |
| 5.3 | 観測地点コードの解除 | SpotForm、ManageSpotsService | 空欄 → `null` | 登録と編集の保存 |
| 5.4 | 編集対象がない | ManageSpotsService、SpotWebExceptionHandler、not-found.html | `SpotNotFoundException` | 登録と編集の保存 |
| 5.5 | 自分の名前は重複にしない | ManageSpotsService、SpotRepository | `existsByName(name, excluding)` | 登録と編集の保存 |
| 6.1 | 削除の確認 | list.html、form.html | `hx-confirm` | – |
| 6.2 | 削除して一覧と地図から除く | SpotListController | DELETE /spots/{id}、`HX-Redirect` | – |
| 6.3 | 確認の取り消し | htmx | 要求を送らない | – |
| 6.4 | 削除対象がない | SpotListController、SpotNotice | `HX-Redirect: /spots?notice=not-found` | – |
| 7.1 | 全件の一覧を提供（方位は 1〜4 つ、値の小さい順） | FindSpotsUseCase、SpotView | `findAll()`、`SpotView.seawardBearingsDeg` | – |
| 7.2 | 比較対象だけの一覧 | FindSpotsUseCase | `findComparisonTargets()` | – |
| 7.3 | 識別子で1件 | FindSpotsUseCase | `findById(SpotId)` | – |
| 7.4 | 該当なしを明示 | FindSpotsUseCase | `Optional.empty()` | – |
| 7.5 | 種別の識別子と表記 | SpotType | `id()`、`label()` | – |
| 7.6 | 観測地点コードを入力どおりに | SpotView | `@Nullable String tideStationCode` | – |
| 7.7 | 読み取り専用 | SpotView | 不変の record、変更不可の List | – |
| 8.1 | 共通ヘッダー | layout.html、NavigationRegistry | `NavigationItem` | – |
| 8.2 | フッターの3つの出典 | layout.html | – | – |
| 8.3 | 地図上の OSM の出典 | base-map.js | Leaflet の attribution | – |
| 8.4 | 必要なタイルだけ取得 | base-map.js | 標準の TileLayer | – |
| 8.5 | 初回起動で保存領域を用意 | Flyway、V1__create_spot.sql、compose.yaml | – | – |
| 8.6 | 再起動しても保持 | PostgreSQL、compose.yaml の名前付きボリューム | – | – |
| 8.7 | トップページは一覧 | HomeController、LetsGoFishingWebProperties | GET / → /spots | – |
| 8.8 | 認証なし | （Spring Security を入れない） | – | – |
| 8.9 | 存在しない画面 | error/404.html、GlobalExceptionHandler | – | – |
| 8.10 | 後続の画面も同じ骨格 | layout.html、NavigationRegistry | `layout(title, content, scripts)` | – |
| 9.1 | 新規（位置が未指定）と0件の一覧を初期範囲で開く | spot-form-map.js、spot-list-map.js、form.html | `data-locate-current`、`applyInitialMapExtent` | 地図の初期範囲 |
| 9.2 | まず日本全体を出し、現在地を求める | initial-map-extent.js、base-map.js | `showJapan`、`navigator.geolocation.getCurrentPosition` | 地図の初期範囲 |
| 9.3 | 都道府県の区域の全体が収まる範囲へ移す | InitialMapExtentController、FindInitialMapExtentService、PrefectureArea、GeoPolygon、GeoJsonPrefectureAreaSource、prefecture-areas.geojson、initial-map-extent.js | POST /spots/initial-map-extent、`MapExtent` | 地図の初期範囲 |
| 9.4 | 許可されない・取得できないときは日本全体のまま | initial-map-extent.js | 状態 `unavailable` | 地図の初期範囲 |
| 9.5 | 10 秒で打ち切る | initial-map-extent.js | 状態 `timed-out` | 地図の初期範囲 |
| 9.6 | どの都道府県にも属さない | FindInitialMapExtentService、InitialMapExtentController、initial-map-extent.js | `Optional.empty()` → 204 → 状態 `outside` | 地図の初期範囲 |
| 9.7 | 先に地図を操作したら変えない | initial-map-extent.js | 状態 `cancelled` | 地図の初期範囲 |
| 9.8 | 編集と1件以上の一覧では現在地を求めない | spot-form-map.js、spot-list-map.js、form.html | `data-locate-current="false"`、件数で分岐 | – |
| 9.9 | 現在地と都道府県を保存しない | InitialMapExtentController、FindInitialMapExtentService | DB に触れない、ログに出さない、`Cache-Control: no-store` | – |

## コンポーネントとインターフェース

| コンポーネント | 層 | 役割 | 要件 | 主な依存 | 契約 |
|---|---|---|---|---|---|
| FindSpotsUseCase / FindSpotsService | spots の公開 API / application | 釣り場の読み取り | 4.1、4.6、7.1〜7.7 | SpotRepository (P0) | Service |
| ManageSpotsUseCase / ManageSpotsService | spots の公開 API / application | 登録・編集・切り替え・削除 | 1.3、1.6、1.7、2.2、4.5、5.2〜5.5、6.2、6.4 | SpotRepository (P0) | Service |
| Spot と値オブジェクト | spots の domain | 不変条件、正規化、並び順 | 1.7、2.1、2.4、2.6、2.7、2.8、2.10、3.1、4.1、2.11〜2.14、3.6、3.16 | SpotConstraints (P0) | State |
| SpotRepository / SpotPersistenceAdapter | application / adapter/out | 保存と読み出し、例外の変換 | 1.8、2.2、4.6、8.5、8.6 | PostgreSQL (P0) | Service |
| SpotFormController、SpotForm | adapter/in/web | フォームの表示、検証、保存 | 1.3〜1.8、2.1〜2.9、5.1〜5.4 | ManageSpotsUseCase (P0)、FindSpotsUseCase (P0) | API |
| SpotListController | adapter/in/web | 一覧、切り替え、削除 | 4.1〜4.5、6.1〜6.4 | FindSpotsUseCase (P0)、ManageSpotsUseCase (P0) | API |
| SpotWebExceptionHandler | adapter/in/web | spots の業務例外の画面 | 5.4、6.4 | – | API |
| 共通レイアウトと NavigationRegistry | core | 骨格、ナビ、出典 | 8.1、8.2、8.10 | – | State |
| HomeController、エラー画面、GlobalExceptionHandler、RequestIdFilter | core | トップ、404、5xx、要求 ID | 8.7、8.9 | – | API |
| 地図の JavaScript（base-map、geo、spot-form-map、spot-list-map） | ブラウザ | 地図の操作と表示 | 1.1、1.2、2.9、3.3〜3.5、4.2〜4.4、8.3、8.4 | Leaflet (P0)、OSM タイル (P1) | – |
| htmx-setup.js | ブラウザ | htmx の応答の扱い | 4.5、6.2 | htmx (P0) | – |
| スキーマとプロジェクトの土台 | 資源 / ビルド | DB の初期化、ローカル環境、検査 | 8.5、8.6、8.8 | PostgreSQL (P0) | Batch |
| FindInitialMapExtentUseCase / FindInitialMapExtentService | spots の公開 API / application | 現在地から都道府県の区域の範囲を求める | 9.3、9.6、9.9 | PrefectureAreaSource (P0) | Service |
| PrefectureArea、GeoPolygon | spots の domain | 区域が点を含むかの判定と範囲 | 9.3、9.6 | – | State |
| PrefectureAreaSource / GeoJsonPrefectureAreaSource | application / adapter/out | 同梱した境界データの読み込み | 9.3 | prefecture-areas.geojson (P0)、Jackson (P0) | Service |
| InitialMapExtentController、CurrentLocationForm | adapter/in/web | 現在地を受けて範囲を返す | 9.3、9.6、9.9 | FindInitialMapExtentUseCase (P0) | API |
| initial-map-extent.js | ブラウザ | 現在地の取得、打ち切り、地図の移動 | 4.4、9.1〜9.8 | Geolocation API (P1)、Leaflet (P0) | State |
| tools/prefecture-areas | 開発用の手順 | 境界データの作成 | 9.3 | Natural Earth、mapshaper（作成時だけ） | Batch |
| （方位）DistinctElements | adapter/in/web | リストの要素の重複の検査 | 2.13、2.14 | Bean Validation (P0) | – |
| （方位）bearing-inputs.js | ブラウザ | 方位の欄の追加・削除・増減・添字の振り直し | 2.9、3.7〜3.15 | geo.js (P0) | State |
| （方位）V5__add_spot_seaward_bearings.sql | 資源 | 列の追加、既存の方位の引き継ぎ、旧バージョンの書き込みの同期 | 3.17 | PostgreSQL (P0) | Batch |

### spots の公開 API

#### FindSpotsUseCase

| 項目 | 内容 |
|---|---|
| 役割 | 他のモジュールと自分の画面に、釣り場を読み取り専用で提供する |
| 要件 | 4.1、4.6、7.1、7.2、7.3、7.4、7.5、7.6、7.7 |

**責務と制約**
- （方位）`SpotView.seawardBearingsDeg` は 1〜4 つの方位を値の小さい順に持つ。重複はない（3.16、7.1）
- 結果は常に名前順（`SpotOrder`）。`findComparisonTargets` は `findAll` を比較対象フラグで絞ったもので、並び順も同じ
- 要求ごとに DB から読む。アプリのメモリにキャッシュしない（4.6、ECS のタスクが複数になっても一致させる）
- 観測地点コードの実在の確認や最寄りの地点の選択は行わない（7.6）

**依存**
- 呼ばれる側: spots の Web アダプタ、spot-comparison の出力アダプタ（将来）、marine-conditions は呼ばない（P0）
- 呼ぶ側: SpotRepository（P0）

**契約**: Service [x] / API [ ] / Event [ ] / Batch [ ] / State [ ]

##### サービスのインターフェース
```java
package com.letsgofishing.spots;

@PrimaryPort
@NamedInterface("query")   // 他のモジュールに渡すのはこの型と SpotView、SpotId、SpotType だけ
public interface FindSpotsUseCase {
    /** すべての釣り場を名前順で返す。0件なら空のリスト。 */
    List<SpotView> findAll();

    /** 比較対象フラグが有効な釣り場だけを、findAll と同じ順で返す。 */
    List<SpotView> findComparisonTargets();

    /** 該当がなければ Optional.empty() を返す（例外にしない）。 */
    Optional<SpotView> findById(SpotId id);
}

@NamedInterface("query")
public record SpotView(
        SpotId id,
        String name,                       // 前後の空白を除いたもの
        Coordinates location,              // core の値。緯度・経度（度）
        SpotType type,
        List<Integer> seawardBearingsDeg,  // （方位）1〜4 つ、各 0〜359、値の小さい順、重複なし。変更できないリスト
        @Nullable String memo,             // 未入力なら null
        boolean comparisonTarget,
        @Nullable String tideStationCode)  // 英大文字 2 文字。上書きがなければ null
{
    // 正規の構築子: List.copyOf で写す。件数・範囲・順・重複は検査しない（作るのは spots の Spot#toView だけで、そこで守られている）

    /** （方位）移行用。方位が 1 つの古い形の構築子。spot-comparison の改訂の後に消す。 */
    public SpotView(SpotId id, String name, Coordinates location, SpotType type, int seawardBearingDeg,
            @Nullable String memo, boolean comparisonTarget, @Nullable String tideStationCode);

    /** （方位）移行用。最も小さい方位を返す。spot-comparison が seawardBearingsDeg() に移ったら消す。 */
    public int seawardBearingDeg();
}

@NamedInterface("query")
public record SpotId(UUID value) {
    public static SpotId generate();
    public static SpotId parse(String text);   // 形式が誤りなら IllegalArgumentException
}

@NamedInterface("query")
public enum SpotType {
    BREAKWATER("breakwater", "堤防"),
    ROCKY("rocky", "磯"),
    SURF("surf", "サーフ");
    public String id();      // 表示言語に依存しない識別子
    public String label();   // 日本語の表記
}
```
- 事前条件: なし
- 事後条件: 返すリストは変更できない（`List.copyOf`）。要素は不変の record（7.7）
- 不変条件: `SpotView` の各値は、保存した時点の業務ルールを満たしていたもの。その後に業務ルールが変わっても、保存済みの釣り場はそのまま返す（下の「Spot と値オブジェクト」を参照）
- 境界の検査: `ModularityTest` で、`spots::query` に含まれる型が上の4つだけであることを確かめる
- （方位）移行用の構築子とアクセサに `@Deprecated` は付けない。comparison が使っているので、`-Xlint:all` と `-Werror` で comparison のビルドが落ちるため。消す時期は「再検証が必要になる変更」と「対象外」の移行の後片付けで管理する

#### ManageSpotsUseCase

| 項目 | 内容 |
|---|---|
| 役割 | 釣り場の登録・編集・比較対象の切り替え・削除と、名前の使用可否の判定 |
| 要件 | 1.3、1.6、1.7、2.2、4.5、5.2、5.3、5.4、5.5、6.2、6.4 |

**責務と制約**
- 1回の呼び出しを1つのトランザクションにする（`jakarta.transaction.Transactional`）
- 名前の重複は前後の空白を除いた完全一致で判定する。編集では自分自身を除く（5.5）
- `ManageSpotsUseCase`、`SpotDraft`、`SpotConstraints`、業務例外、`SpotStorageException` は名前付きインターフェース `spots::query` に含めない。他のモジュールからは使えない
- メモが空白だけなら `null`、観測地点コードが空なら `null`（上書きの解除、5.3）

**依存**
- 呼ばれる側: SpotFormController、SpotListController（P0）
- 呼ぶ側: SpotRepository（P0）

**契約**: Service [x] / API [ ] / Event [ ] / Batch [ ] / State [ ]

##### サービスのインターフェース
```java
package com.letsgofishing.spots;

@PrimaryPort
public interface ManageSpotsUseCase {
    /** @throws DuplicateSpotNameException 名前が重複している
     *  @throws SpotStorageException 保存先の障害 */
    SpotId register(SpotDraft draft);

    /** @throws SpotNotFoundException 対象がない
     *  @throws DuplicateSpotNameException 名前が重複している（自分自身は除く）
     *  @throws SpotStorageException 保存先の障害 */
    void revise(SpotId id, SpotDraft draft);

    /** @throws SpotNotFoundException 対象がない */
    SpotView changeComparisonTarget(SpotId id, boolean comparisonTarget);

    /** @throws SpotNotFoundException 対象がない */
    void delete(SpotId id);

    /** 前後の空白を除いた名前が、excluding 以外の釣り場で使われていなければ true。 */
    boolean isNameAvailable(String name, @Nullable SpotId excluding);
}

/** 入力アダプタで検証を通った値。ドメインの生成で不変条件を再確認する。 */
public record SpotDraft(
        String name,
        Coordinates location,
        SpotType type,
        List<Integer> seawardBearingsDeg,   // （方位）入力の順のまま。並べ替えと検査はドメインで行う
        @Nullable String memo,
        boolean comparisonTarget,
        @Nullable String tideStationCode) {

    /** （方位）移行用。方位が 1 つの古い形の構築子。comparison のテストが使う。移行の後片付けで消す。 */
    public SpotDraft(String name, Coordinates location, SpotType type, int seawardBearingDeg,
            @Nullable String memo, boolean comparisonTarget, @Nullable String tideStationCode) { ... }
}

public final class SpotConstraints {
    public static final int NAME_MAX_LENGTH = 50;
    public static final int MEMO_MAX_LENGTH = 1000;
    public static final String LATITUDE_MIN = "20", LATITUDE_MAX = "46";     // 注釈で使うため文字列
    public static final String LONGITUDE_MIN = "122", LONGITUDE_MAX = "154";
    public static final int BEARING_MIN_DEG = 0, BEARING_MAX_DEG = 359;
    public static final int BEARINGS_MIN_COUNT = 1, BEARINGS_MAX_COUNT = 4;   // （方位）1 つの釣り場の方位の数
    public static final int DEFAULT_BEARING_DEG = 180;                        // （方位）新規と追加の初期値（南）
    public static final String TIDE_STATION_CODE_PATTERN = "^[A-Za-z0-9]{2}$";
}

public final class SpotNotFoundException extends BusinessException {      // code: spots.not-found
    public SpotNotFoundException(SpotId id);
}
public final class DuplicateSpotNameException extends BusinessException { // code: spots.duplicate-name
    public DuplicateSpotNameException(String name);
}
/** 保存先（DB）の障害。業務例外ではない。保存フォームだけが捕まえて再表示する。 */
public final class SpotStorageException extends RuntimeException {
    public SpotStorageException(String message, Throwable cause);
}
```
- 事前条件: `SpotDraft` は入力アダプタの検証を通っている。通っていない値はドメインの生成で `IllegalArgumentException`（想定外の失敗）になる
- 事後条件: `register` は新しい `SpotId` を返す。`revise` と `changeComparisonTarget` はコミット後に他の利用者の読み取りに反映される（4.6）

**実装メモ**
- 連携: `ManageSpotsService` は `config/SpotsConfig` で `@Bean` として生成する。`@Transactional` の代理（CGLIB）のため、クラスと公開メソッドを `final` にしない
- 検証: 重複の判定は `SpotRepository.existsByName` で行い、最後の砦として DB の一意制約を使う
- リスク: 同時に編集したときは後勝ち（research.md の判断）

### spots の domain

#### Spot と値オブジェクト

| 項目 | 内容 |
|---|---|
| 役割 | 釣り場の集約。値の正規化と不変条件を守る |
| 要件 | 1.7、2.1、2.4、2.6、2.7、2.8、2.10、3.1、4.1、2.11〜2.14、3.6、3.16 |

**責務と制約**
- `Spot`（record）: `SpotId id`、`SpotName name`、`Coordinates location`、`SpotType type`、`SeawardBearings seawardBearings`（方位）、`@Nullable String memo`、`boolean comparisonTarget`、`@Nullable TideStationCode tideStationCode`
  - 生成の経路を2つに分け、検査する範囲を変える

    | 経路 | 使う場所 | 検査すること |
    |---|---|---|
    | `Spot.register(SpotId, SpotDraft)`、`spot.revise(SpotDraft)` | ユースケース（登録・編集） | 構造上の制約に加え、業務ルール（名前 1〜50 文字、位置が日本周辺＝緯度 20〜46・経度 122〜154（両端を含む）、メモ 1000 文字以下、観測地点コードの形式） |
    | `Spot.restore(...)` | 永続化アダプタ（DB からの読み出し） | 構造上の制約だけ（名前が空でない、座標が地球上の範囲、方位の並び（1〜4 つ、各 0〜359、重複なし）、観測地点コードが英大文字 2 文字か `null`） |

  - こうしておくと、業務ルール（範囲や上限）を後で狭めても、保存済みの行の読み出しが失敗しない。ルールに合わなくなった釣り場は、次に編集したときに新しいルールで検査される
  - `spot.withComparisonTarget(boolean)` は業務ルールを再検査しない（フラグだけを変える）。`spot.toView()` で `SpotView` に変える
- `SpotName`: 前後の空白を `String.strip()`（全角スペース U+3000 を含む `Character.isWhitespace` の空白）で除く。登録・編集では 1〜50 文字（コードポイント）
- `SeawardBearing`: 0〜359 の整数度（北 0°、時計回り、岸から海へ向かう方向）
- （方位）`SeawardBearings`（record、`List<SeawardBearing> values`）: 構造上の制約として、1〜4 つ（`BEARINGS_MIN_COUNT`〜`BEARINGS_MAX_COUNT`）で、同じ値を含まないことを常に守る。生成時に値の小さい順に並べ、変更できないリストで持つ。値の近さは問わない（2.14）。`static SeawardBearings ofDegrees(List<Integer> degrees)` と `List<Integer> degrees()`、`SeawardBearing smallest()`（古い列に書く値）を持つ。違反は `IllegalArgumentException`
- `TideStationCode`: `String.strip()` で前後の空白を除いた英数字 2 文字を英大文字に揃える。実在は確かめない（2.10）
- `SpotOrder.BY_NAME`: `Collator.getInstance(Locale.JAPANESE)` で名前を比べ、同じなら識別子で比べる
- 違反は `IllegalArgumentException`（入力アダプタの検証を通った後では起こらない想定）

**契約**: Service [ ] / API [ ] / Event [ ] / Batch [ ] / State [x]

##### 状態の管理
- 状態のモデル: 登録 → 編集・切り替え（何度でも） → 削除。削除は物理削除
- 永続化と整合性: 1つの釣り場が1つの集約。集約の間に参照はない
- 同時実行: 後勝ち。名前の一意性だけは DB の一意制約で守る

### spots の application と永続化

#### SpotRepository / SpotPersistenceAdapter

| 項目 | 内容 |
|---|---|
| 役割 | 釣り場の保存・読み出し・削除。技術の例外を出力 port の約束に変える |
| 要件 | 1.8、2.2、4.6、5.5、8.5、8.6 |

**責務と制約**
- `spot` テーブルだけを読み書きする。JPA のエンティティはアダプタの外に出さない
- DB から読んだ行は `Spot.restore` でドメインに戻す（業務ルールは再検査しない）
- （方位）方位は新しい列 `seaward_bearings_deg` だけから読む。書くときは新しい列に値の小さい順の配列を、古い列 `seaward_bearing_deg` に最も小さい方位を書く（旧バージョンのタスクが読めるようにする。移行の段階）
- `save` は `saveAndFlush` で SQL をすぐに流す。一意制約（`spot_name_key`）の違反は `DuplicateSpotNameException`、その他の `DataAccessException` は `SpotStorageException` に変える
- 読み出しの `DataAccessException` は変換しない（想定外の失敗として共通のハンドラで 5xx にする）

**依存**
- 呼ばれる側: FindSpotsService、ManageSpotsService（P0）
- 外部: PostgreSQL 17（P0）、Spring Data JPA（P0）

**契約**: Service [x] / API [ ] / Event [ ] / Batch [ ] / State [ ]

##### サービスのインターフェース
```java
package com.letsgofishing.spots.application;

@SecondaryPort
public interface SpotRepository {
    List<Spot> findAll();                                   // 並び順は約束しない
    Optional<Spot> findById(SpotId id);
    boolean existsByName(SpotName name, @Nullable SpotId excluding);
    /** 新規なら追加、既存なら上書き。
     *  @throws DuplicateSpotNameException 一意制約の違反
     *  @throws SpotStorageException その他の保存の失敗 */
    void save(Spot spot);
    /** 削除したら true、対象がなければ false。 */
    boolean deleteById(SpotId id);
}
```

### spots の Web アダプタ

#### SpotFormController と SpotForm

| 項目 | 内容 |
|---|---|
| 役割 | 新規・編集のフォームの表示、入力の検証、保存、エラーの再表示 |
| 要件 | 1.3、1.4、1.5、1.6、1.7、1.8、2.1〜2.9、5.1、5.2、5.3、5.4 |

**責務と制約**
- 業務判断を持たない。検証は Bean Validation、重複の判定は `ManageSpotsUseCase.isNameAvailable` に任せる
- `@InitBinder` で `name` と `tideStationCode` の前後の空白を `String.strip()` で除き、空文字を `null` にする（ドメインと同じ空白の定義にそろえる。全角スペースも除く）。メモは入力のまま受け取る
- 入力の誤り（重複を含む）は 422、`SpotStorageException` は 503 でフォームを再表示する。どちらも入力した値（緯度・経度・方位を含む）をフォームに戻す（2.9、1.8）
- `SpotStorageException` を捕まえたときだけ、ここで ERROR のログを1回出す（要求 ID は MDC に入っている）
- 成功したら `303 See Other` で `/spots` へ相対リダイレクトする

**契約**: Service [ ] / API [x] / Event [ ] / Batch [ ] / State [ ]

##### API の契約
| メソッド | パス | 要求 | 応答 | エラー |
|---|---|---|---|---|
| GET | /spots/new | – | 200 `spots/form`（比較対象は有効、地図は地図の初期範囲（#53）、方位は 180 の欄が 1 つ（方位）） | – |
| POST | /spots | フォーム（下表） | 303 → /spots | 422 入力の誤り・重複、503 保存の失敗 |
| GET | /spots/{id}/edit | – | 200 `spots/form`（現在の値、マーカーと矢印） | 404 見つからない（不正な識別子を含む） |
| POST | /spots/{id} | フォーム（下表） | 303 → /spots | 404、422、503 |

**フォームの項目（`SpotForm`）**

| 項目 | 型 | 検証 | エラーの文言のキー |
|---|---|---|---|
| name | String | `@NotNull`、`@MaxCodePoints(NAME_MAX_LENGTH)` | `spots.name.required`、`spots.name.too-long`、`spots.name.duplicate` |
| latitude | Double | `@NotNull`、`@DecimalMin(LATITUDE_MIN)`、`@DecimalMax(LATITUDE_MAX)` | `spots.location.required`、`spots.location.out-of-japan` |
| longitude | Double | 同上（経度の範囲） | 同上 |
| type | SpotType | `@NotNull`、列挙にない値は型の不一致 | `spots.type.invalid` |
| seawardBearingsDeg（方位） | `List<@NotNull @Min(0) @Max(359) Integer>` | リストに `@NotEmpty`、`@Size(max = BEARINGS_MAX_COUNT)`、`@DistinctElements`。要素の整数でない値は型の不一致 | 要素: `spots.bearing.invalid`。リスト: `spots.bearings.required`、`spots.bearings.too-many`、`spots.bearings.duplicate` |
| memo | String | `@MaxCodePoints(MEMO_MAX_LENGTH)` | `spots.memo.too-long` |
| comparisonTarget | boolean | – （新規の初期値は true） | – |
| tideStationCode | String | `@Pattern(TIDE_STATION_CODE_PATTERN)`（`null` は通す） | `spots.tide-station-code.invalid` |

- 緯度と経度のエラーは、地図の近くの1か所にまとめて表示する（2.3、2.4）
- 型の不一致（`typeMismatch`）の文言も `i18n/spots.properties` に置く（例: `typeMismatch.spotForm.seawardBearingsDeg`。添字付きのフィールド `seawardBearingsDeg[1]` の型の不一致もこのキーで引ける）
- （方位）方位の欄の名前は `seawardBearingsDeg[0]`〜`[3]`（添字は 0 から連続）。要素のエラーはその欄の横に、リストのエラー（件数、重複）は方位のまとまりの先頭に出す（2.6、2.11〜2.13）
- （方位）`SpotForm.forNew()` は方位を `[DEFAULT_BEARING_DEG]` にする（3.7）。`SpotForm.from(spot)` は値の小さい順のすべての方位を入れる（5.1）。検証エラーの再表示では、送られた順と値（拒否値を含む）のまま欄を描く（2.9）
- （方位）Spring のデータバインドは、添字付きの欄の値を型に変換してからリストを伸ばす。そのため、末尾の欄の型の不一致（例: `[90, "abc"]`）ではリストが伸びず、その欄が描かれない。422 で再表示する前に、`SpotFormController` は `BindingResult` にある `seawardBearingsDeg[i]` のエラーの最大の添字 + 1 まで、リストの末尾を `null` で埋める。エラーのある欄は `th:field` が拒否値を出すので、入力した値も残る（2.6、2.9）
- （方位）そのため `SpotFormController` は `@Valid` を使わず、データバインドの後にリストを埋めてから Bean Validation を呼ぶ（`SpringValidatorAdapter`）。`@Valid` だと埋める前のリストを検証するので、唯一の欄が "abc" のときに型の不一致に加えて「方位がない」（2.11）のエラーも出てしまう。型の不一致のある欄は、埋めた `null` に `@NotNull` のエラーを重ねない
- （方位）`SpotFormController` は `defaultBearingDeg`（180）と `maxBearingCount`（4）をモデルに入れ、`form.html` が方位のまとまりの `data-*` に書く
- （方位）`DistinctElements`: `List<?>` に付ける制約注釈。`null` の要素を除いて、等しい値が 2 つ以上あれば違反（要素の `@NotNull` と二重に出さない）。`MaxCodePoints` と同じく `adapter/in/web` に置く

#### SpotListController

| 項目 | 内容 |
|---|---|
| 役割 | 一覧と地図の表示、比較対象フラグの切り替え、削除 |
| 要件 | 4.1、4.2、4.3、4.4、4.5、6.1、6.2、6.3、6.4 |

**責務と制約**
- 一覧は `FindSpotsUseCase.findAll()` の結果を、名前・種別（日本語）・方位・比較対象・観測地点コード（あれば）の列で表示する。（方位）方位の列は、値の小さい順に `spots.list.bearing`（`{0}°`）を「・」でつないで出す（例: 90°・270°。4.1）
- 地図のマーカーの情報は `SpotMapMarker`（識別子、名前、緯度、経度、種別の表記、方位の並び（方位）、編集画面のパス）の JSON にし、Thymeleaf で地図の要素の `data-spots` 属性に入れる（HTML のエスケープが効く）
- 告知（`notice=deleted` / `not-found`）は列挙 `SpotNotice` で受け取る。知らない値は無視する

**契約**: Service [ ] / API [x] / Event [ ] / Batch [ ] / State [ ]

##### API の契約
| メソッド | パス | 要求 | 応答 | エラー |
|---|---|---|---|---|
| GET | /spots | `notice`（任意） | 200 `spots/list` | – |
| PUT | /spots/{id}/comparison-target | `comparisonTarget=true\|false`（htmx、`hx-vals` で反転した値を送る） | 200 `spots/fragments/comparison-toggle` | 404 同じ形の部分 HTML（見つからない旨と再読み込みの操作） |
| DELETE | /spots/{id} | htmx（`hx-confirm` で確認したあと） | 200、`HX-Redirect: /spots?notice=deleted` | 対象がなければ 200、`HX-Redirect: /spots?notice=not-found` |

- 削除の確認（6.1、6.3）は htmx の `hx-confirm` によるブラウザの確認ダイアログで行う。取り消したときは要求を送らない
- 削除は一覧の各行と編集画面の両方に置く。削除のあとは一覧を読み直すので、地図からもマーカーが消える（6.2）

#### SpotWebExceptionHandler

- `@ControllerAdvice(assignableTypes = {SpotFormController.class, SpotListController.class})`
- `SpotNotFoundException` と、`{id}` が UUID として読めない場合（`MethodArgumentTypeMismatchException`）を 404 にする。htmx の要求なら `spots/fragments/comparison-toggle` の「見つからない」形、そうでなければ `spots/not-found`（一覧への導線つき）を返す（5.4）
- `DuplicateSpotNameException` はコントローラーの中で扱うので、ここでは扱わない

### 地図の初期範囲（#53）

#### FindInitialMapExtentUseCase / FindInitialMapExtentService

| 項目 | 内容 |
|---|---|
| 役割 | 現在地を含む都道府県の区域を探し、その全体が収まる範囲を返す |
| 要件 | 9.3、9.6、9.9 |

**責務と制約**
- 区域は起動時に `PrefectureAreaSource.loadAll()` で1回だけ読み、不変のリストで持つ。同梱の静的なデータなので、アプリのメモリに持ってよい（DB のデータをキャッシュしない方針の対象外）。0件なら `IllegalStateException` で起動を失敗させる（データの欠落に起動時に気づく）
- 都道府県コードの昇順、同じ都道府県では区域の名前の順に調べ、最初に現在地を含んだ区域の範囲を返す。境界の線の上の点はどちらかの区域に決まればよい
- 現在地は引数で受け取るだけで、保存もログへの出力もしない（9.9）。DB に触れないので `@Transactional` は付けない
- `spots::query` に含めない。spots の中の Web アダプタだけが使う

**契約**: Service [x] / API [ ] / Event [ ] / Batch [ ] / State [ ]

##### サービスのインターフェース
```java
package com.letsgofishing.spots;

@PrimaryPort
public interface FindInitialMapExtentUseCase {
    /** 現在地を含む都道府県の区域の全体が収まる範囲。どの区域にも属さなければ Optional.empty()。 */
    Optional<MapExtent> findInitialMapExtent(Coordinates currentLocation);
}

/** 地図の範囲（度）。south ≤ north、west ≤ east。日本の区域だけを扱うので日付変更線をまたがない。 */
public record MapExtent(double south, double west, double north, double east) {
    // 生成時に south ≤ north、west ≤ east と、緯度・経度の範囲を確かめる（違反は IllegalArgumentException）
}
```

```java
package com.letsgofishing.spots.application;

@SecondaryPort
public interface PrefectureAreaSource {
    /** すべての都道府県の区域。並び順は約束しない。 */
    List<PrefectureArea> loadAll();
}
```

#### PrefectureArea と GeoPolygon（domain）

```java
package com.letsgofishing.spots.domain;

/** 都道府県の区域。範囲を生成時に計算して持つため、record でなく不変の final クラス（record 風のアクセサ） */
public final class PrefectureArea(
        String prefectureCode,          // JIS X 0401 の2桁（"01"〜"47"）
        String prefectureName,          // 例: "東京都"
        @Nullable String areaName,      // 分けた区域の名前（例: "小笠原諸島"）。分けていなければ null
        List<GeoPolygon> polygons) {    // 1つ以上
    public boolean contains(Coordinates point);   // いずれかの多角形が含めば true
    public MapExtent extent();                     // すべての多角形が収まる範囲（生成時に計算して持つ）
}

/** 多角形。最初の環が外周、残りが穴。各環は閉じている（最初と最後の点が同じ）。外接矩形を生成時に計算して持つ不変の final クラス */
public final class GeoPolygon(List<List<Coordinates>> rings) {
    public boolean contains(Coordinates point);   // 外接矩形の外なら false。中なら全ての環に偶奇則を当てる
}
```
- 偶奇則（ray casting）は経度を x、緯度を y とする平面の計算で足りる（日本の範囲では区域の判定に十分。日付変更線をまたがない）
- 不変条件の違反（環の点が4つ未満、閉じていない、多角形が0個）は `IllegalArgumentException`

#### GeoJsonPrefectureAreaSource（adapter/out/boundary）

- `@Component`。`classpath:spots/prefecture-areas.geojson` を Jackson で読み、`FeatureCollection` の各 `Feature` を `PrefectureArea` にする
- 各 `Feature` の `properties` は `prefectureCode`、`prefectureName`、`areaName`（null 可）。`geometry` は `Polygon` か `MultiPolygon`（座標は [経度, 緯度]）
- 形が違う・読めないときは `IllegalStateException`（起動を失敗させる）

#### 境界データ（prefecture-areas.geojson）と作り方（tools/prefecture-areas）

- 入手元は Natural Earth の `ne_10m_admin_1_states_provinces`（パブリックドメイン）。`iso_3166_2` が `JP-01`〜`JP-47` のものだけを使う。47 件そろっていることを `build.sh` と `GeoJsonPrefectureAreaSourceTest` で確かめる
- `build.sh` は mapshaper で、日本の抜き出し → 島ごとに分解 → 簡略化（形を保つ。ファイルを 1MB 以下にする。形を保つ処理は地物ごとに働くので、小さな島を残すために分解の後に行う） → 区域の割り当て → 区域ごとに結合 → 属性を `prefectureCode`、`prefectureName`、`areaName` にそろえて書き出す。mapshaper の版は `build.sh` で固定する
- 区域の分け方（島の代表点の緯度・経度で割り当てる。要件 9.3 のただし書き）

  | 都道府県 | 区域 | 割り当て |
  |---|---|---|
  | 東京都 | 本土 / 伊豆諸島 / 小笠原諸島 | 緯度 35.0 以上 → 本土（`areaName` は null）、28.0 以上 35.0 未満 → 伊豆諸島、28.0 未満 → 小笠原諸島 |
  | 鹿児島県 | 本土 / トカラ列島・奄美群島 | 緯度 30.1 以上 → 本土（甑島・種子島・屋久島・三島村を含む）、30.1 未満 → トカラ列島・奄美群島 |
  | 沖縄県 | 沖縄諸島 / 宮古・八重山諸島 / 大東諸島 | 経度 126.0 未満 → 宮古・八重山諸島、130.0 以上 → 大東諸島、それ以外 → 沖縄諸島 |
  | ほかの 44 道府県 | 分けない | 全体を1つの区域にする（`areaName` は null） |

- Natural Earth 5.1.1 は奄美群島（喜界島〜与論島）を沖縄県（JP-47）の地物に入れているので、`build.sh` は区域の割り当ての前に、JP-47 の島のうち代表点が経度 128.3 以上かつ緯度 27.0 以上のものを鹿児島県へ移す（硫黄鳥島・伊平屋島は沖縄県に残る）
- Natural Earth は実効支配に沿った境界を既定とするので、北方領土などは日本の都道府県に含まれないことがある。その地点では区域が決まらず日本全体のまま（9.6）
- 縮尺が 1/1000 万なので海岸線が粗く、海岸のすぐそばの現在地は海上と判定されることがある（9.6 の扱いになる）。research.md のリスクを参照

#### InitialMapExtentController と CurrentLocationForm（adapter/in/web）

| メソッド | パス | 要求 | 応答 | エラー |
|---|---|---|---|---|
| POST | /spots/initial-map-extent | フォーム（`latitude`、`longitude`。`fetch` で `application/x-www-form-urlencoded` を送る） | 200 `application/json` `{"south":…,"west":…,"north":…,"east":…}`、区域が決まらなければ 204。どちらも `Cache-Control: no-store` | 400 値がない・数でない・緯度 -90〜90、経度 -180〜180 の外。コントローラーが `BindingResult` で受けて本文なしで返す（Spring の既定の処理は拒否した値を WARN でログに出すため）。`Cache-Control: no-store` を付ける |

- 現在地を URL（クエリ文字列）に入れず、要求の本文で送る。ALB や CloudFront のアクセスログに現在地が残らないようにする（9.9）
- 現在地をログに出さない。例外のメッセージにも入れない（9.9）
- 日本周辺の範囲（要件 2.4）では検証しない。範囲外は区域が決まらず 204 になる（9.6）

#### initial-map-extent.js（ブラウザ）

```js
/**
 * 地図を日本全体で表示し、現在地の都道府県の区域が決まればその範囲へ移す（要件 9.2〜9.7）。
 * @param {L.Map} map 対象の地図
 * @param {HTMLElement} element 地図の要素。状態を data-initial-map-extent に出す
 * @param {{timeoutMs?: number}} [options] 打ち切るまでの時間（既定 10000。テストのために変えられる）
 */
export function applyInitialMapExtent(map, element, options = {}) {}
```
- `navigator.geolocation` がない、または安全なコンテキストでないときは、すぐに `unavailable` にする
- `getCurrentPosition` の設定は `enableHighAccuracy: false`、`maximumAge: 600000`（10 分以内の位置を使い回してよい）、`timeout: 10000`
- サーバーへの要求は `fetch`（同じオリジン、`POST`、`Accept: application/json`）。htmx は使わない（部分 HTML を差し替えないため）
- 現在地を `localStorage` などに残さない（9.9）

### core

#### 共通レイアウト（layout.html）と NavigationRegistry

| 項目 | 内容 |
|---|---|
| 役割 | すべての画面の骨格、ナビゲーション、出典の表示 |
| 要件 | 8.1、8.2、8.10 |

**責務と制約**
- `layout(title, content, scripts)` のフラグメント。後続の画面は `th:replace="~{layout :: layout(~{::title}, ~{::main}, ~{::scripts})}"` の形で使う（`scripts` は省略できる）
- ヘッダー: アプリ名（トップへのリンク）と、`${@navigationRegistry.items()}` のリンク
- フッター: 次の3つを常に出す（8.2）
  - 「© OpenStreetMap contributors」（https://www.openstreetmap.org/copyright へのリンク）
  - 「Weather data by Open-Meteo.com」（https://open-meteo.com/ へのリンク）と「CC BY 4.0」（https://creativecommons.org/licenses/by/4.0/ へのリンク）
  - 「出典：気象庁ホームページ（潮位表）を加工して作成」
- `<head>` で htmx、`htmx-setup.js`、`app.css` を読み込む。Leaflet は地図のある画面だけが `scripts` で読み込む

```java
package com.letsgofishing.core.web;

public record NavigationItem(String label, String path, int order) {}

public final class NavigationRegistry {
    public NavigationRegistry(List<NavigationItem> items);  // Spring が全 Bean を渡す
    public List<NavigationItem> items();                     // order の昇順
}
```
- `spots` は `SpotsConfig` で `new NavigationItem("釣り場", "/spots", 10)` を登録する

#### HomeController、エラー画面、GlobalExceptionHandler、RequestIdFilter

| 項目 | 内容 |
|---|---|
| 役割 | トップページ、存在しない画面、想定外の失敗、要求 ID |
| 要件 | 8.7、8.9（あわせて steering の error-handling.md） |

- `HomeController`: `GET /` を `letsgofishing.web.home-path`（既定 `/spots`）へ相対リダイレクトする（8.7）。`core` は `spots` の型に依存しない
- `error/404.html`: Spring Boot の既定のエラー処理（`BasicErrorController`）が、存在しない画面のときに描く。共通レイアウトの中に「ページが見つかりません」とトップへの導線を出す（8.9）
- `GlobalExceptionHandler`: `@ControllerAdvice` の最も低い優先度で `Exception` を受け、ERROR のログ（スタックトレース付き）を1回出し、500 を返す。htmx の要求（`HX-Request` ヘッダー）なら `fragments/error-panel`、そうでなければ `error/5xx` を描き、要求 ID だけを表示する。Spring MVC の 4xx の例外（`ErrorResponse` を実装するもの）は扱わず、既定の処理に任せる
- `RequestIdFilter`: `X-Amzn-Trace-Id` があればそれを、なければ新しい UUID を MDC の `requestId` と要求の属性に入れる。要求が終わったら MDC から消す
- `htmx-setup.js`: `htmx.config.responseHandling` を「204 は差し替えない、2xx・404・409・422 は差し替える、5xx はエラーとして差し替える、その他はエラーで差し替えない」にする。`htmx:sendError` を受けて、要求の差し替え先に `fragments/error-panel` と同じ見た目のメッセージと再読み込みの操作を出す

### ブラウザの部品（概要だけ）

| 部品 | 役割 | 要件 |
|---|---|---|
| `core/base-map.js` | `createBaseMap(element)` で Leaflet の地図を作る。タイルは `https://tile.openstreetmap.org/{z}/{x}/{y}.png`（最大ズーム 19）、出典「© OpenStreetMap contributors」。`JAPAN_BOUNDS`（緯度 20〜46、経度 122〜154）を表示する関数を持つ。先読みのプラグインは使わない | 8.3、8.4、4.4 |
| `spots/geo.js` | `initialBearingDeg(from, to)`: 大圏の初期方位を整数に丸め、0〜359 に収める。（方位）`stepBearingDeg(text, deltaDeg, defaultDeg)`: 欄の文字列が 0〜359 の整数ならそれを、そうでなければ `defaultDeg` を起点に `deltaDeg` を足し、`((v + d) % 360 + 360) % 360` で一周させる | 3.1、3.4、3.13、3.14 |
| `spots/spot-form-map.js` | （方位）方位の欄の管理は `bearing-inputs.js` に任せ、その通知で欄ごとの矢印を描き直す。方位指定のモードは対象の行を持ち、地図のクリックをその行の欄にだけ書く。状態は `data-arrow-degs`（正しい値の欄の角度を画面の並び順にカンマでつなぐ。なければ ""）と `data-picking`（指定中の行の番号か ""）に出す。以下は改訂前からの責務: フォームの値から地図の状態を作る（再表示でもマーカーと矢印を戻す）。クリックとドラッグで緯度・経度（小数第6位まで）を更新し、緯度・経度の入力欄を直接変えたときもマーカーを動かす。方位の入力に合わせて矢印（回転させた `DivIcon`）を描き直す。方位指定のモードを持ち、位置が未指定なら案内を出して方位を変えない。位置が未指定で `data-locate-current="true"`（新規の画面）なら地図の初期範囲で開き、編集の画面では位置が空でも日本全体で開く（#53） | 1.1、1.2、2.9、3.3、3.4、3.5、5.1、9.1、9.8 |
| `spots/spot-list-map.js` | `data-spots` の JSON からマーカーを置く。1件以上なら全マーカーが収まる範囲（1件ならその地点をズーム 12）、0件なら地図の初期範囲で開く（#53）。ポップアップは DOM と `textContent` で作り、名前・種別・方位（方位: すべてを「・」でつなぐ）・編集画面へのリンクを出す | 4.2、4.3、4.4、9.1、9.8 |
| `spots/bearing-inputs.js`（方位） | `initBearingInputs(group, { onChange })`: 方位のまとまりの要素（`data-default-bearing-deg`、`data-max-count`）を受け取り、行の追加（`<template>` の写し、値は既定値）・削除・増減のボタン（`data-bearing-step`）を扱う。追加・削除のたびに欄の名前と id を `seawardBearingsDeg[i]` / `seawardBearingsDeg{i}` に、見出しを「方位 i+1」に振り直し、追加と削除のボタンの `disabled` を件数で決める。欄の値を変えたら `onChange` を呼ぶ。`rows()` で各行の入力欄と方位指定のボタンを返す。行の中のボタン（増減の 4 つ、地図で方位を指定、削除）には、どの方位の何の操作かを表す `aria-label`（例:「方位 2 を 5° 減らす」「方位 2 を 45° 増やす」「方位 2 を地図で指定」「方位 2 を削除」）を付け、番号を振り直すときにラベルも振り直す。ラベルの文言は `i18n/spots.properties` に置き、行のひな形と JavaScript の両方が同じ文言を使えるよう、まとまりの要素の `data-*` に書く | 2.9、3.7〜3.15 |
| `spots/initial-map-extent.js` | 地図の初期範囲（上の「地図の初期範囲」を参照）。`showJapan` の後に現在地を求め、サーバーの答えで `fitBounds` する | 9.2〜9.7 |

- E2E テストのために、地図の状態（マーカーの有無、矢印の角度、案内の表示）を DOM の `data-*` 属性にも反映する

## データモデル

### ドメインモデル
- 集約は `Spot` の1つだけ。集約の間の参照はない
- 登録・編集の業務ルール: 名前は 1〜50 文字で一意（一意性は保存時に確かめる）、位置は日本周辺、メモは 1000 文字以下
- 常に守る構造上の制約: 名前が空でない、座標が地球上の範囲、方位は 1〜4 つで各 0〜359・重複なし（方位）、観測地点コードは英大文字 2 文字か `null`（DB の制約と同じ範囲。重複なしはドメインだけで守る）
- ドメインイベントは持たない（他のモジュールは要求のたびに読み取る）

### 物理データモデル（`V1__create_spot.sql`）

| 列 | 型 | 制約 | 対応する値 |
|---|---|---|---|
| id | uuid | PRIMARY KEY | `SpotId` |
| name | varchar(50) | NOT NULL、UNIQUE（`spot_name_key`） | `SpotName`（前後の空白を除いたもの） |
| latitude | double precision | NOT NULL、CHECK -90〜90 | `Coordinates.latitude` |
| longitude | double precision | NOT NULL、CHECK -180〜180 | `Coordinates.longitude` |
| spot_type | varchar(20) | NOT NULL、CHECK IN ('BREAKWATER', 'ROCKY', 'SURF') | `SpotType` の定数名 |
| seaward_bearing_deg | smallint | NOT NULL、CHECK 0〜359 | （方位）移行の間だけ残す。最も小さい方位を書く。後の作業で消す |
| seaward_bearings_deg（方位、V5） | smallint[] | NOT NULL、CHECK（`spot_seaward_bearings_deg_check`）: `cardinality` が 1〜4、`array_position(..., NULL) IS NULL`、すべての要素が 0〜359 | `SeawardBearings`（値の小さい順） |
| memo | varchar(1000) | NULL 可 | メモ |
| comparison_target | boolean | NOT NULL、DEFAULT true | 比較対象フラグ |
| tide_station_code | varchar(2) | NULL 可 | `TideStationCode` |

- 日本周辺の範囲は業務ルールなので DB の CHECK には入れず、ドメインと入力の検証で守る（範囲を変えるときにマイグレーションを要らなくする）
- 名前順の並びはアプリで行うので、名前の索引は一意制約のものだけで足りる
- 今後の列の追加・削除は、後方互換のマイグレーションの手順（deployment.md、ADR-0016）に従う

### 方位の列の移行（方位、`V5__add_spot_seaward_bearings.sql`）
1. `ALTER TABLE spot ADD COLUMN seaward_bearings_deg smallint[]`
2. `UPDATE spot SET seaward_bearings_deg = ARRAY[seaward_bearing_deg]`（既存の釣り場の方位を、ただ 1 つの方位として引き継ぐ。3.17）
3. 関数 `spot_sync_seaward_bearings()` とトリガー `spot_sync_seaward_bearings_trg`（`BEFORE INSERT OR UPDATE ON spot FOR EACH ROW`）を作る
   - INSERT で `seaward_bearings_deg` が NULL なら `ARRAY[NEW.seaward_bearing_deg]` にする（旧バージョンの登録）
   - UPDATE で古い列だけが変わった（`NEW.seaward_bearing_deg IS DISTINCT FROM OLD.seaward_bearing_deg` かつ新しい列が変わっていない）なら `ARRAY[NEW.seaward_bearing_deg]` にする（旧バージョンの編集）
   - この改訂のコードは古い列に最も小さい方位を書くので、新しい列と食い違わない
4. `ALTER COLUMN seaward_bearings_deg SET NOT NULL` と CHECK 制約を足す（NOT NULL の検査は BEFORE のトリガーの後なので、旧バージョンの INSERT も通る）
- 後の作業（対象外、チケット #64）: トリガーと関数、古い列とその CHECK 制約を消すマイグレーション。spot-comparison の改訂が本番に出て、旧バージョンのタスクが残っていないことを確かめてから行う

## 設定

| キー | 値 | 理由 |
|---|---|---|
| `spring.profiles.default` | `local` | `./gradlew bootRun` だけで起動できる（8.5） |
| `spring.jpa.open-in-view` | `false` | architecture.md |
| `spring.jpa.hibernate.ddl-auto` | `validate` | スキーマは Flyway で作り、ずれは起動時に見つける |
| `spring.messages.basename` | `i18n/core,i18n/spots` | 文言をモジュールごとに分ける。後続のモジュールはここに1つ足す |
| `server.tomcat.use-relative-redirects` | `true` | deployment.md（CloudFront の背後） |
| `server.shutdown` | `graceful` | deployment.md |
| `server.error.include-stacktrace`、`include-message` | `never` | error-handling.md |
| `management.endpoint.health.probes.enabled` | `true` | ALB のヘルスチェック（`/actuator/health/readiness`） |
| `logging.structured.format.console`（prod） | `ecs` | 構造化ログ（JSON）。`requestId` を含める |
| `letsgofishing.web.home-path` | `/spots` | トップページの遷移先（8.7） |

- ローカル（`local`）: `spring-boot-docker-compose` が `compose.yaml` の PostgreSQL を起動して接続する。データは名前付きボリュームに残る（8.6）
- 本番（`prod`）: DB の接続先と資格情報は環境変数（ECS のタスク定義の `secrets`）から受け取る

## エラー処理

### 方針
steering の error-handling.md に従う。この機能に固有の点だけを書く。

| 場面 | 分類 | 応答 | ログ |
|---|---|---|---|
| フォームの入力の誤り（2.1、2.3〜2.8） | 入力の誤り | 422、全項目のエラーと入力値付きでフォームを再表示 | なし |
| 名前の重複（2.2） | 業務ルールの違反 | 422、名前欄のエラーとして再表示（他の入力の誤りとまとめて出す） | DEBUG |
| 編集・切り替え・削除の対象がない（5.4、6.4） | 業務ルールの違反 | 404 の画面か部分 HTML。削除だけは一覧へ移って告知を出す | DEBUG |
| 保存の失敗（1.8） | 想定外の失敗（例外として扱う） | 503、「保存できませんでした」と入力値付きでフォームを再表示 | ERROR（フォームのコントローラーで1回） |
| 入力の誤りの再表示の途中での読み出しの失敗（名前の使用可否の判定、編集の再表示での読み直し） | 想定外の失敗 | 500、共通のエラー画面（読み出しの失敗は変換しない方針どおり。1.8 は保存の失敗だけを対象にする） | ERROR（共通のハンドラで1回） |
| 値の型が合わない、UTF-8 として読めない値 | 入力の誤り | 400、共通レイアウトの `error/4xx`（core の共通のハンドラ） | DEBUG |
| 読み出しの失敗、その他の例外 | 想定外の失敗 | 500、共通のエラー画面か部分 HTML（要求 ID だけ） | ERROR（共通のハンドラで1回） |
| 存在しない画面（8.9） | – | 404、共通レイアウトの中の案内 | なし |
| 現在地の許可がない・取得できない・打ち切り・先に操作（9.4、9.5、9.7） | –（ブラウザの中） | 日本全体のまま。エラーの表示は出さない | なし |
| 現在地がどの区域にも属さない（9.6） | – | 204。日本全体のまま | なし |
| 初期範囲の要求の値の誤り | 入力の誤り | 400（コントローラーが `BindingResult` で受けて返す。型の不一致も含む）。ブラウザは日本全体のまま | DEBUG（現在地の値は出さない） |
| 境界データが読めない・形が違う | 想定外の失敗 | 起動を失敗させる | ERROR（起動時） |
| （方位）方位が 0 個・5 つ以上・同じ値がある（2.11〜2.13） | 入力の誤り | 422、方位のまとまりの先頭にエラー、ほかの項目のエラーとまとめて再表示 | なし |
| （方位）方位の欄の添字が 256 以上など、画面から送れない形の要求 | 入力の誤り | 400、共通レイアウトの `error/4xx`（`SpotFormController` の `@InitBinder` が、数字でない添字と 256 以上の添字をデータバインドの前に `MalformedBearingFieldException` にし、`SpotWebExceptionHandler` が扱う。Spring の `InvalidPropertyException` は扱わず、方位の欄でない原因は core の共通のハンドラの 500 に任せる） | DEBUG |

- 名前の重複は error-handling.md の表では 409 だが、フォームの再表示をほかの入力の誤りと同じ扱いにするため 422 にする（1つの応答に複数の項目のエラーをまとめて出す、2.9）
- 保存の失敗だけは共通のハンドラに任せず、フォームを再表示する（要件 1.8。research.md の判断を参照）

### 監視
- 釣り場のメモの本文はログに出さない（error-handling.md）
- ERROR は、保存の失敗と想定外の失敗だけで出る。ALB の 5xx のアラームで気づける

## テスト戦略

### 単体テスト（Spring を起動しない）
- `SpotName`: 前後の空白（全角スペースを含む）を除く、0文字と51文字（絵文字を含む、コードポイントで数える）を拒否する（2.1、2.2）
- `TideStationCode`: `"ab"` を `"AB"` に揃える、3文字や記号を拒否する、実在しないコードも受け付ける（1.7、2.8、2.10）
- `Spot`: 登録では日本周辺の範囲の両端（20、46、122、154）を受け付け、外を拒否する。メモ 1000 文字を受け付け 1001 文字を拒否する（2.4、2.7）。`Spot.restore` は日本周辺の外の座標や 1001 文字のメモでも復元できる（業務ルールを後で変えても保存済みの釣り場を読める、8.6）
- `SpotOrder`: 日本語の名前を決まった順に並べ、同じ名前の順位は識別子で決まる（4.1、7.2）
- `ManageSpotsService`（フェイクの `SpotRepository`）: 重複で `DuplicateSpotNameException`、編集で自分の名前は重複にしない、観測地点コードの空欄で上書きを解除する、存在しない識別子で `SpotNotFoundException`、メモが空白だけなら `null`（2.2、5.3、5.4、5.5、6.4）
- `FindSpotsService`: 比較対象だけの一覧が全件と同じ順で絞られている、存在しない識別子で `Optional.empty()`、返したリストを変更できない（7.2、7.4、7.7）
- `GeoPolygon`（#53）: 四角形の内・外・穴の中、凹んだ多角形のくぼみ、外接矩形の外を判定する。閉じていない環と点が4つ未満の環を拒否する（9.3、9.6）
- `PrefectureArea`（#53）: 複数の多角形のどれかが含めば含む。範囲がすべての多角形を収める（9.3）
- `FindInitialMapExtentService`（#53、フェイクの `PrefectureAreaSource`）: 含む区域の範囲を返す、どれも含まなければ `Optional.empty()`、境界上で複数が含むときはコードの小さい方、区域が0件なら生成で失敗する（9.3、9.6）
- `MapExtent`（#53）: 南が北より大きい・西が東より大きい・範囲外の値を拒否する
- `SeawardBearings`（方位）: [270, 90] を [90, 270] に並べる。0 個と 5 つを拒否し、1 つと 4 つを受け付ける。同じ値（90 と 90）を拒否し、近い値（85 と 95）を受け付ける。返すリストを変更できない。`smallest()` が最も小さい方位（2.11〜2.14、3.6、3.16）
- `Spot`（方位）: 登録・編集・復元で方位の並びを受け取り、`toView()` が値の小さい順の `seawardBearingsDeg` を返す
- `SpotView`（方位、`SpotRecordsTest`）: 移行用の構築子が 1 つの方位の並びを作る。`seawardBearingDeg()` が最も小さい方位を返す。`seawardBearingsDeg` を変更できない（7.7）
- `DistinctElements`（方位）: null の要素を数えない、重複を違反にする、空と null のリストを通す（件数は別の制約が見る）

### 結合テスト
- `SpotPersistenceAdapterTest`（Testcontainers の PostgreSQL 17）: 空の DB に Flyway のマイグレーションが通る（8.5）。（方位）方位を 4 つ持つ釣り場を保存して読み直すと値の小さい順に戻り、古い列には最も小さい方位が入る。`ddl-auto=validate` が配列の列で通る。保存・上書き・削除・`existsByName` の除外が動く。同じ名前を2件保存すると `DuplicateSpotNameException` になる（2.2）
- 再起動しても保持すること（8.6）: 同じコンテナに対してアプリのコンテキストを2回起動し、1回目に保存した釣り場を2回目に読める
- `SpotSeawardBearingsMigrationTest`（方位、Testcontainers。Flyway の `target` で V4 まで流してから行を入れ、V5 を流す）: 既存の行の方位が 1 つの並びとして引き継がれる（3.17）。V5 の後に新しい列を含まない INSERT と古い列だけの UPDATE（旧バージョンの書き込み）をすると、新しい列が `ARRAY[古い列]` にそろう。両方の列を書く UPDATE ではトリガーが新しい列を上書きしない。CHECK が 0 個・5 つ・360 を拒否する
- `SpotFormControllerTest`（`@WebMvcTest`）: 複数の項目の入力の誤りと重複が同時に 422 で表示され、入力値（緯度・経度・方位を含む）が残る（2.1〜2.9）。（方位）2 つ目の方位だけが "abc" か 360 のとき、その欄にだけエラーが出て、ほかの欄の値も残る（2.6、2.9）。方位がない・5 つ・同じ値の 2 つで、まとまりの先頭にそれぞれの文言が出る（2.11〜2.13）。85 と 95 は保存できる（2.14）。新規の画面に 180 の欄が 1 つある（3.7）。編集の画面に値の小さい順のすべての欄がある（5.1）。増減のボタン 4 つが欄ごとにある（3.12）。`SpotStorageException` で 503 とメッセージと入力値（1.8）。存在しない識別子の編集で 404 と一覧への導線（5.4）。新規の比較対象の初期値（1.5）。種別の3つの選択肢（1.4）。方位の説明の表示（3.2）
- `SpotListControllerTest`（`@WebMvcTest`）: 名前順の一覧と日本語の種別、観測地点コードの表示（4.1）。（方位）方位が「90°・270°」と出て、`data-spots` の JSON に方位の並びが入る（4.1、4.3）。0件の案内（4.4）。切り替えが部分 HTML を返す（4.5）。削除の `HX-Redirect` と、対象がないときの `notice=not-found`（6.2、6.4）。名前に `<script>` を含んでも、`data-spots` の中でエスケープされる
- `CommonLayoutTest`（`@SpringBootTest` + MockMvc）: すべての画面のフッターに3つの出典がある（8.2）。ヘッダーにナビゲーションがある（8.1）。`/` が `/spots` へリダイレクトする（8.7）。存在しない URL が共通レイアウトの 404 になる（8.9）。想定外の例外が要求 ID だけの 5xx になる
- `ModularityTest` と `HexagonalArchitectureTest`: モジュールの依存、公開 API 以外への依存、`spots::query` に含まれる型が `FindSpotsUseCase`・`SpotView`・`SpotId`・`SpotType` だけであること（#53 の `FindInitialMapExtentUseCase`・`MapExtent` が入っていないこと）、ヘキサゴナルの向き、`domain` と `application` が素の Java であること
- `GeoJsonPrefectureAreaSourceTest`（#53、同梱のデータを実際に読む）: 47 都道府県のコードがそろう。東京都・鹿児島県・沖縄県が表の区域に分かれ、ほかは1区域。代表的な地点（各都道府県の県庁所在地の付近、横須賀・銚子などの海に近い市街地、父島、八丈島、奄美大島、石垣島、南大東島）が期待する区域に入る。日本海・太平洋の沖合とソウルはどの区域にも入らない（9.3、9.6）。ファイルが 1MB 以下
- `InitialMapExtentControllerTest`（#53、`@WebMvcTest`）: 区域が決まれば 200 と JSON の4つの値、決まらなければ 204、どちらも `Cache-Control: no-store`。値がない・数でない・範囲外は 400。GET は 405（現在地を URL に入れない）（9.3、9.6、9.9）
- `SpotFormControllerTest` / `SpotListControllerTest`（#53 で追加）: 新規の画面の地図に `data-locate-current="true"`、編集の画面に `"false"` が出る（9.1、9.8）

### アーキテクチャの図の生成（`./gradlew architectureDocs`）
- `ArchitectureDocumentationTest` は Spring Modulith の `Documenter` で、全モジュールの依存の図、モジュールごとの図、Application Module Canvas を `docs/architecture/generated/` に書き出す。通常の `./gradlew test` では実行せず（タグで除外）、ソースツリーを書き換えない
- `architectureDocs` タスクは、生成のあとに PlantUML で `.puml` を SVG に変換する。変換はローカルで完結させ、外部の描画サーバーは使わない（Graphviz に頼らない配置エンジンを使えるかは実装時に確かめる）
- 生成し直しても差分が出ないこと（2回続けて実行して同じ出力になること）を確かめる。CI ではプルリクエストのたびに生成し直し、差分が出たら失敗にする（ADR-0018）

### E2E テスト（Playwright for Java、`./gradlew e2eTest`）
採用の判断は ADR-0017 に記録し、tech.md の「テスト」と deployment.md の「CI/CD の流れ」に同期した。OSM のタイルの要求は Playwright で差し止め、空の画像を返す。テストからネットワークに出ない。

- **実行する場所**: ローカルでは `./gradlew e2eTest` で実行する。CI ではプルリクエストのたびに `./gradlew build` に続けて実行し、失敗したらマージしない。CI のワークフローはこの spec の対象外なので、deployment の作業への申し送りとする（「再検証が必要になる変更」を参照）
- **前提**: Docker（Testcontainers）と、Playwright のブラウザ（Chromium）。ブラウザは `e2eTest` タスクの前に Playwright の CLI で取得する
- 新規登録: 地図のクリックで緯度・経度が入り、マーカーのドラッグで更新され、保存すると一覧に出る（1.1、1.2、1.3）
- 方位: 数値の入力で矢印の角度が変わる。方位指定のモードで真南の地点をクリックすると 180 前後が入る。位置が未指定なら案内が出て方位は変わらない（3.3、3.4、3.5）
- 入力の誤りの再表示: 誤った値で保存すると、マーカーと矢印が入力した位置と方位のまま残る（2.9）
- 一覧の地図: 全マーカーが表示範囲に収まり、マーカーのポップアップに名前・種別・方位・編集へのリンクが出る。地図に OSM の出典が出る（4.2、4.3、8.3）
- 比較対象の切り替えと削除: 切り替えてもページは読み直されない。削除の確認を取り消すと何も変わらず、同意すると一覧と地図から消える（4.5、6.1、6.2、6.3）
- 地図の初期範囲（#53、`InitialMapExtentE2ETest`）。現在地は Playwright の文脈の `geolocation` と `permissions`、または `addInitScript` で差し替えた `navigator.geolocation` で与える
  - 現在地（横浜市の付近）を許可すると、新規登録の画面と0件の一覧の地図が `applied` になり、地図の範囲が神奈川県を収め、日本全体より狭い（9.1、9.3、4.4）
  - 現在地の許可がないと `unavailable` になり、地図は日本全体のまま。フォームの入力と保存ができる（9.4）
  - 現在地が返らないまま 10 秒たつと `timed-out` になり、その後に現在地を返しても範囲が変わらない（9.5）。待ち時間は Playwright の Clock で進める
  - 現在地を返す前に地図をクリックすると `cancelled` になり、その後に現在地を返しても範囲が変わらない（9.7）
  - 沖合の現在地では `outside` になり、日本全体のまま（9.6）
  - 釣り場が1件以上ある一覧と、編集の画面の地図には `data-initial-map-extent` が付かない（9.8）
- 既存の E2E の文脈は現在地を許可しないので、新規の画面の地図は今までどおり日本全体で開く（既存のテストの前提を変えない）
- 方位の欄（方位、`SpotBearingsE2ETest`）
  - 新規の画面は 180 の欄が 1 つで、削除のボタンが無効。追加すると 180 の欄が増え、矢印が増える。4 つで追加のボタンが無効になる（3.7〜3.9、3.11）
  - 359 で ▲ → 4、2 で ▼▼ → 317、空欄で ▲ → 185、"abc" で ▼ → 175。押すたびに `data-arrow-degs` が変わる（3.13、3.14）。ボタンは `aria-label`（「方位 1 を 5° 増やす」など）で探し、行を削除した後はラベルの番号も振り直されている
  - 2 つ目の行の「地図で方位を指定」で真東をクリックすると、2 つ目の欄だけが 90 前後になる（3.4）
  - 2 つ目の行を削除すると、その欄と矢印が消え、残りの欄の名前が `seawardBearingsDeg[0]` から振り直される（3.10）
  - 90 と 270 で保存すると、一覧に「90°・270°」、マーカーのポップアップに両方の方位が出て、編集の画面に 2 つの欄と 2 つの矢印が戻る（4.1、4.3、5.1）
  - 同じ値の 2 つで保存すると、エラーとともに 2 つの欄と矢印が残る（2.9、2.13）

## セキュリティ

- 認証と認可は持たない（ADR-0015、8.8）。Spring Security を入れないので CSRF の対策もない。URL を知っている人は誰でも釣り場を変更できることを前提とする
- 利用者が入力した文字列（名前、メモ）は、Thymeleaf の `th:text` と属性のエスケープで出す。地図のポップアップは `textContent` で作り、HTML として解釈しない
- SQL は JPA の引数付きの問い合わせだけを使う
- 現在地（#53）: 利用者の許可を得たときだけブラウザが取得し、このアプリのサーバーにだけ要求の本文で送る。サーバーは区域の判定に使ったら捨て、DB・ログ・セッションに残さない。ブラウザの保存領域にも残さない（9.9）。逆ジオコーダなどの外部のサービスに送らない

## 性能

- 想定は数十件の釣り場と数人の利用者。一覧は全件を読んでからアプリで並べる
- 100件を超えて一覧の表示が遅くなったら、DB の照合順序（ICU）での並び替えか、ページ分けを検討する
- 地図の初期範囲（#53）: 区域は 50 前後で、外接矩形で大半を先に除くので、1回の判定は数ミリ秒以内の見込み。境界データ（1MB 以下）は起動時に1回だけ読む。ブラウザには範囲の4つの値だけを返し、境界データは送らない

## 用語集の差分（#53）

「地図の初期範囲」「都道府県の区域」「現在地」は日本語と定義を `docs/glossary/spots.yaml` に足した（`en: null`）。英語名とコード上の場所は、そのコードを作るタスクで書く。

| 用語 | 英語名 | コード上の場所 |
|---|---|---|
| 地図の初期範囲 | `initialMapExtent` | `java:com.letsgofishing.spots.FindInitialMapExtentUseCase#findInitialMapExtent`、`java:com.letsgofishing.spots.MapExtent` |
| 都道府県の区域 | `PrefectureArea` | `java:com.letsgofishing.spots.domain.PrefectureArea` |
| 現在地 | `currentLocation` | `java:com.letsgofishing.spots.adapter.in.web.CurrentLocationForm` |

## 用語集の差分（方位）

| 用語 | 変更 | 英語名 | コード上の場所 |
|---|---|---|---|
| 海側の方位 | 定義に「1 つの釣り場は 1〜4 つ持つ」を足す。コード上の場所を 1 つの方位の値（`SeawardBearing`、`SpotConstraints#BEARING_MIN_DEG`・`BEARING_MAX_DEG`）に絞る | `seawardBearingDeg`（変えない） | `java:com.letsgofishing.spots.domain.SeawardBearing` ほか |
| 海側の方位の並び（新規） | 釣り場が持つ 1〜4 つの海側の方位。値の小さい順で、同じ値を含まない | `seawardBearingsDeg` | `java:com.letsgofishing.spots.SpotView#seawardBearingsDeg`、`java:com.letsgofishing.spots.SpotDraft#seawardBearingsDeg`、`java:com.letsgofishing.spots.domain.SeawardBearings`、`java:com.letsgofishing.spots.adapter.in.web.SpotMapMarker#seawardBearingsDeg`、`java:com.letsgofishing.spots.SpotConstraints#BEARINGS_MAX_COUNT`、`db:spot.seaward_bearings_deg` |
| 方位の既定値（新規） | 新規の画面と、方位を足したときの初期値。180 度（南） | `DEFAULT_BEARING_DEG` | `java:com.letsgofishing.spots.SpotConstraints#DEFAULT_BEARING_DEG` |

- 移行用の `SpotView#seawardBearingDeg()` と古い列 `db:spot.seaward_bearing_deg` は、移行の後片付けで消えるまで「海側の方位」のコード上の場所に残す

## 改訂履歴
- 2026-12-25（#53）: 要件 9（地図の初期範囲）と要件 4.4 の変更を反映した。都道府県の判定は同梱した Natural Earth の境界データでサーバーが行う。既存の公開 API（`spots::query`）、DB、共通レイアウト、出典の表示は変えない
- 2026-12-25（方位）: 要件 2.6、2.9、2.11〜2.14、3.3〜3.17、4.1、4.3、5.1、7.1 を反映した。方位は `spot.seaward_bearings_deg`（`smallint[]`）に持ち、無停止のデプロイのため古い列は残してトリガーで同期する。`SpotView` は方位の並びを返し、spot-comparison の改訂までの間だけ古い形の構築子とアクセサを残す
- 2026-12-26（方位、設計レビュー）: 後片付けをチケット #64 にし、本番へのデプロイを spot-comparison の改訂と合わせることを「移行の段階」に書いた。行の中のボタンに方位の番号付きの `aria-label` を付けることを足した
- 2026-12-26（方位、設計レビュー 2 回目）: 末尾の方位の欄の型の不一致で欄が消えないよう、422 の再表示の前に方位のリストをエラーの最大の添字まで `null` で埋めることを「SpotFormController と SpotForm」に足した
- 2026-12-26（方位、実装 9.7）: 方位のリストを埋めてから検証するため `@Valid` をやめて検証を明示的に呼ぶこと、画面から送れない添字の 400 を `SpotWebExceptionHandler` で返すことを、実装に合わせて直した
- 2026-12-26（方位、実装の検証の後）: 追加・削除の後のフォーカスの移動と、方位指定を Esc で取り消さないことを「方位の欄の操作」「地図による方位の指定」に書いた。地図の要素の使われない `data-default-bearing-deg` をやめた。画面から送れない方位の欄は専用の例外 `MalformedBearingFieldException` で 400 にし、方位の欄でない `InvalidPropertyException` を 400 で隠さないようにした
