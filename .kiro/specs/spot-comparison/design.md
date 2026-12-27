# 技術設計書: spot-comparison

## 概要

**目的**: spot-comparison は、比較対象の釣り場について、今日から 3 日後までのうち選んだ 1 日の条件を「釣り場（行）× 時間帯（列）」の一覧で表示し、各セルに参考スコアとその根拠を添える。波の予報地点が遠いこと、データの欠け、古いデータ、潮位の代替値、出典も画面に示す。スコアは参考値で、最終的な判断は利用者が下す。

**利用者**: 利用者は比較画面（`/comparison`）で日付・表示間隔・表示範囲を切り替えながら釣行先を決める。運用者は設定ファイル（`letsgofishing.comparison.*`）で採点パラメータと表示の設定を変え、アプリケーションを再起動して反映する。

**影響**: `comparison` モジュール（判断支援の領域）を新しく作る。上流の `spots`（`FindSpotsUseCase`）と `conditions`（`MarineConditionsUseCase`）は公開 API を呼ぶだけで、変更しない。DB の表は持たない。共通レイアウトのナビゲーションに「比較」を足す。

**改訂（2026-12-27、風速の危険度・体感温度・複数の方位）**: 実装済みの comparison に 3 つを足す。(1) 風速の危険度 5 段階を、風速と最大瞬間風速のそれぞれのしきい値で判定して高いほうを採り、風速の採点を段階ごとの点数に置き換える。(2) 気温（conditions が提供済み）と風速から体感温度を求めて表示する（採点には使わない）。(3) 海側の方位の並び（spots が提供済み）の方位ごとに風向の関係と点数を判定し、最も良い方位を採用する。風速が設定した値以上の追い風は減点にする。上流の公開 API・DB・URL は変えない。設定は `scoring.wind-speed` を `scoring.wind-danger` に置き換え、`scoring.wind-direction` に強い追い風の 2 つのキーを足す。spots の移行用の API（`SpotView#seawardBearingDeg()`）を呼ばなくなるので、この改訂が本番に出ると spots の後片付け（#64）に着手できる。本文では、この改訂で足した・変えた箇所に「（風・方位）」と書く。

### 目標
- 要件 1〜11 のとおりに、比較画面と参考スコアを提供する
- 採点を Spring に依存しない純粋な関数にし、同じ入力から常に同じスコアと根拠を出す（要件 5.11）
- 一部の釣り場やソースが取れなくても、画面全体をエラーにしない（要件 7.4、8.3）
- 一覧の 1 回の表示につき、1 釣り場あたり条件データを 1 回だけ要求する（要件 11.3）

### 対象外
- 釣り場の登録・編集・削除と比較対象の切り替え（spot-registry）
- 条件データの取得・正規化・保存（marine-conditions）
- 釣果に基づく採点、魚種別の推奨、通知、スマートフォン向けの最適化、4 日以上先の比較、採点設定の画面からの編集
- 潮位のグラフ（要件 4.4・4.5 を構造で満たすため、グラフを作らない）
- （風・方位）体感温度・気温による採点、足場・柵の有無・風裏などの釣り場の属性を使う採点
- （風・方位）spots の移行用の API と古い列の削除（spots の作業。#64）

## 境界の約束

### この spec が持つもの
- **`comparison` モジュール**: 選択（日付・表示間隔・表示範囲）の解釈、列にする時刻の選び方、16 方位と風向の関係の判定、潮位の動きの判定、参考スコアと根拠の算出、行の警告の導出、比較一覧の組み立て、比較画面
- （風・方位）風速の危険度の判定（段階のしきい値、最大瞬間風速による引き上げ）、体感温度の算出、複数の海側の方位からの採用した方位の選び方、強い追い風の減点。危険度の段階名・海面の様子・判断の目安の文言（`comparison.properties`）
- **公開 API**: 入力 port `CompareSpotsUseCase` と、受け渡しの `record`・列挙（下の「comparison の公開 API」）。他のモジュールには公開しない（名前付きインターフェースを作らない）
- **上流の型の写し**: `SpotType`、`TidePhase`、`TideDatum`、`TideEvent`、`SourceProblem`、`Attribution`、`HourlyValues` と domain の `ConditionsSnapshot`。上流から写すのは `adapter/out/spots`・`adapter/out/conditions` だけ
- **設定**: `letsgofishing.comparison.*`（採点パラメータ、表示上限、日中の開始・終了の時刻、同時に要求する釣り場数の上限）と、運用者の設定ファイルの取り込み（`optional:file:./config/comparison.yml`）
- **画面の文言**: `i18n/comparison.properties`（天気の表示名を含む）、テンプレート `templates/comparison/`
- **人向けの文書**: `docs/operations/comparison-settings.md`（設定ファイルの書き方と既定値）

### 対象外
- spots と conditions のコード・公開 API・保存領域（呼ぶだけ）
- 共通レイアウト・出典のフッター・htmx の共通設定（core。使うだけで変えない）
- 条件データの保存と再利用（conditions の保存期間に任せる。comparison はメモリにも DB にも持たない）

### 許可する依存
- `comparison` → `core`、`spots::query`、`conditions::query`（`@ApplicationModule(allowedDependencies = {"core", "spots::query", "conditions::query"})`）
- 他モジュールの型を使うのは `adapter/out/spots`（`FindSpotsUseCase`、`SpotView`、`SpotType`）と `adapter/out/conditions`（`MarineConditionsUseCase` と結果の型、`InvalidConditionsQueryException`）だけ。`config` からも参照しない
- `domain`・`application` → 公開 API、`core` の素の値（`Coordinates`、`AppTime`）、JDK（`java.time`、`java.util.concurrent`）、SLF4J、JSpecify、jMolecules の注釈
- 画面 → Thymeleaf、htmx 2.0.11（WebJar、core の共通設定）、HTML の Popover API

### 再検証が必要になる変更
- conditions の公開 API の形や列挙の値が変わるとき（`MarineConditions.SCHEMA_VERSION` が上がるとき）— `ConditionsSourceAdapter` の写しと、その網羅の `switch`
- spots の `SpotView`・`SpotType` が変わるとき — `SpotSourceAdapter`
- 設定キーや既定値を変えるとき — `docs/operations/comparison-settings.md`、deployment（本番で設定ファイルを置く方法）
- 表示間隔（`TimeInterval`）の値を足す・変えるとき — 日中の列の検証（要件 9.6）は全値を回すので自動で対象になるが、いまは起動できる運用者の設定が起動しなくなることがある。`docs/operations/comparison-settings.md` の検証の説明
- 同時に要求する釣り場数の上限の既定を上げるとき — conditions の DB 接続の使い方（1 件あたり最大 3）と HikariCP のプール
- 比較画面の URL（`/comparison` のクエリ）を変えるとき — 利用者のブックマーク（naming.md「外部の契約」）
- （風・方位）spots の `SpotView#seawardBearingsDeg` の形（件数 1〜4、値の小さい順、重複なし）が変わるとき — `SpotSourceAdapter`、`WindSideSelector` の同点の決め方（値の小さい方位）
- （風・方位）conditions の `HourlyConditions#temperatureC` の意味（地上 2 m の気温、導いた値ではない）が変わるとき — `ApparentTemperatureRule`
- （風・方位）設定キー `scoring.wind-danger`・`scoring.wind-direction.strong-tail-wind-*` を変えるとき — 運用者の `config/comparison.yml`、本番のタスク定義の環境変数（deployment.md）、`docs/operations/comparison-settings.md`
- （風・方位）spots の移行用の API を消すとき（#64）— comparison は呼ばないので変更なし。comparison のテスト（`ComparisonApplicationIntegrationTest`、`ComparisonE2ETest`）の `SpotDraft` の作り方だけが #64 の対象

## アーキテクチャ

### 既存のアーキテクチャとの関係
- 機能モジュール × ヘキサゴナル（architecture.md）の 3 番目のモジュール。spots の Web アダプタ（Thymeleaf + htmx）と conditions の組み立て（`@ConfigurationProperties` → 素の Java の設定の `record`、ユースケースは `config` で `@Bean`）の型をそのまま使う
- 新しく使う型: htmx の後からの読み込み（`hx-trigger="load"`）と URL への反映（応答ヘッダー `HX-Replace-Url`）、Popover API、運用者の設定ファイルの取り込み（`spring.config.import`）

### アーキテクチャの方式と境界

```mermaid
graph TB
    Browser[ブラウザ]

    subgraph comparison
        Web[ComparisonController]
        UseCase[CompareSpotsUseCase]
        subgraph application
            Service[CompareSpotsService]
            SpotPort[SpotSource]
            CondPort[ConditionsSource]
        end
        subgraph domain
            Resolver[SelectionResolver and ComparableDates]
            Slots[TimeSlotSelector]
            Scorer[ReferenceScorer]
            Rules[WindRelationRule TideMovementRule and NearestTime]
            Assembler[ComparisonAssembler]
        end
        SpotAdapter[SpotSourceAdapter]
        CondAdapter[ConditionsSourceAdapter]
        Config[ComparisonConfig and ComparisonProperties]
    end

    Spots[spots FindSpotsUseCase]
    Conditions[conditions MarineConditionsUseCase]

    Browser --> Web
    Web --> UseCase
    Service -.-> UseCase
    Service --> Resolver
    Service --> SpotPort
    Service --> CondPort
    Service --> Assembler
    Assembler --> Slots
    Assembler --> Scorer
    Assembler --> Rules
    SpotAdapter -.-> SpotPort
    CondAdapter -.-> CondPort
    SpotAdapter --> Spots
    CondAdapter --> Conditions
    Config --> Service
```

- **方式**: 機能モジュール × ヘキサゴナル。点線は「実装する」
- **依存の向き**（左にあるものだけに依存してよい）: `core の値` → `comparison の公開 API` → `domain` → `application` → `adapter`（in・out） → `config`
- **腐敗防止層**: 上流の型は出力アダプタの中で comparison の型に写す。ドメインと画面は上流の型を知らない。写しは同じ概念に同じ英語名を使う（用語集の「1 つの概念に 1 つの英語名」）
- **画面の言葉はアダプタに置く**: ドメインは構造化した結果（列挙・数値・時刻）だけを返し、日本語の文（「向かい風 6.2 m/s（磯）」、天気の表示名、警告の文）は Web アダプタのテンプレートと `comparison.properties` で作る（error-handling.md「ドメインは画面の言葉を持たない」）

### 技術スタック

| 層 | 採用するもの / 版 | この機能での役割 | 備考 |
|---|---|---|---|
| 画面 | Thymeleaf、htmx 2.0.11（WebJar）、HTML の Popover API | 枠と一覧の部分 HTML、後からの読み込み、URL への反映、セルの詳細 | 新しいスクリプトは書かない |
| サーバー | Java 25、Spring Boot 4.1.x、Spring Modulith 2.1.x | ユースケース、モジュールの境界、設定の検証 | 既存と同じ |
| 並行 | JDK の仮想スレッド、`java.util.concurrent.Semaphore` | 釣り場ごとの条件データの要求を並行にし、同時数を抑える | `StructuredTaskScope` は Java 25 でプレビューなので使わない |
| テスト | JUnit、AssertJ、`@WebMvcTest`、Testcontainers、Playwright for Java | 単体、Web アダプタ、全体の起動、E2E | 新しい依存なし |

選定の理由と調査の詳細は `research.md` を参照する。

## ファイル構成の計画

Java のパスは `src/main/java/com/letsgofishing/` からの相対で示す。

### ディレクトリ構成

```
comparison/
├── package-info.java                  # @ApplicationModule(allowedDependencies = {"core", "spots::query", "conditions::query"})
├── CompareSpotsUseCase.java           # 入力 port（@PrimaryPort）: resolveSelection、compare
├── SelectionInput.java                # URL の選択（文字列のまま）
├── Selection.java                     # 解釈した選択（日付、表示間隔、表示範囲、比較できる日付、無効だった項目）
├── TimeInterval.java                  # 表示間隔（1 時間ごと / 3 時間ごと）
├── TimeRange.java                     # 表示範囲（終日 / 日中）
├── SelectionField.java                # 選択の項目（日付・表示間隔・表示範囲）
├── ComparisonTable.java               # 比較一覧（選択、時間帯、行、表示していない件数、出典）
├── SpotRow.java                       # 1 釣り場の行（比較できた / 取得できなかった）
├── DaySummary.java                    # 行の日別の値（日の出入り、潮回り、満干、基準面）
├── Cell.java                          # セル（時刻、条件、参考スコア、最も高い時間帯か）
├── CellConditions.java                # セルの条件（時間別の値、16 方位、風向の関係、潮位の動き）
├── HourlyValues.java                  # 時間別の値の写し（風・降水・天気・波・うねり・潮位）
├── CompassPoint.java                  # 16 方位
├── WindRelation.java                  # 向かい風・追い風・横風
├── AdoptedBearing.java                # （風・方位）採用した方位（度と 16 方位）
├── WindDangerLevel.java               # （風・方位）風速の危険度の 5 段階
├── WindDanger.java                    # （風・方位）判定した危険度（風速による段階、最大瞬間風速による段階）
├── TideMovement.java                  # 潮位の動き（上げ・下げ・満潮付近・干潮付近）
├── ReferenceScore.java                # 参考スコア（算出した / 算出不可）
├── ScoreBasis.java                    # 根拠の 1 項目（採点項目、点数、判定）
├── ScoringItem.java                   # 採点項目の列挙
├── Judgement.java                     # 判定に使った値（採点項目ごとの sealed interface）
├── RowNotice.java                     # 行の警告（sealed interface）
├── DataKind.java                      # 欠けているデータの種類（気象・波・潮汐）
├── SpotType.java                      # 釣り場の種別の写し（堤防・磯・サーフ）
├── TidePhase.java                     # 潮回りの写し
├── TideDatum.java                     # 潮位の基準面の写し
├── TideEvent.java                     # 満潮・干潮の 1 回の写し
├── SourceProblem.java                 # 欠損・代替の理由の写し
├── Attribution.java                   # 出典の写し（表示文、リンク、ライセンス）
├── domain/
│   ├── ComparableDates.java           # 比較できる日付（今日〜3 日後）と既定の日付（翌日）
│   ├── SelectionResolver.java         # 選択の解釈と既定値への置き換え
│   ├── TimeSlotSelector.java          # 列にする時刻（表示間隔 × 表示範囲）
│   ├── DisplaySettings.java           # 表示上限、日中の開始・終了の時刻、同時に要求する釣り場数の上限
│   ├── WindRelationRule.java          # 風向と海側の方位の関係の判定
│   ├── WindSideSelector.java          # （風・方位）方位ごとの関係と点数から、採用した方位を選ぶ
│   ├── WindDangerScale.java           # （風・方位）風速の危険度のしきい値と段階ごとの点数
│   ├── ApparentTemperatureRule.java   # （風・方位）気温と風速から体感温度を求める
│   ├── TideMovementRule.java          # 潮位の動き（上げ・下げ、満干の前後）の判定
│   ├── NearestTime.java               # 前後の時間内で最も近い時刻（満干・日の出入りの前後の判定に共通）
│   ├── ThresholdScale.java            # しきい値の段（値がこれ未満なら何点）
│   ├── ScoringParameters.java         # 採点パラメータ（素の Java）
│   ├── ReferenceScorer.java           # 参考スコアと根拠の算出（純粋な関数。入力の ScoringInput を入れ子に持つ）
│   ├── ComparisonAssembler.java       # 1 釣り場の行の組み立て（セル、最も高い時間帯、行の警告、日別の要約）
│   ├── ComparedSpot.java              # 比較対象の釣り場の写し（名前、座標、種別、海側の方位、地点コード）
│   └── ConditionsSnapshot.java        # 条件データの写し（DailyValues、SourceSnapshot、SourceState を入れ子に持つ）
├── application/
│   ├── CompareSpotsService.java       # 入力 port の実装（@Bean は config）
│   ├── SpotSource.java                # 出力 port: 比較対象の釣り場
│   └── ConditionsSource.java          # 出力 port: 1 釣り場の条件データ（ConditionsLookup を入れ子に持つ）
├── adapter/
│   ├── in/web/
│   │   ├── package-info.java          # @PrimaryAdapter
│   │   └── ComparisonController.java  # GET /comparison（枠）、GET /comparison/table（一覧の部分 HTML）
│   └── out/
│       ├── spots/
│       │   ├── package-info.java      # @Adapter（修飾なし。他モジュールの入力 port を呼ぶため。jMolecules の Secondary adapter は Primary port を参照できない）
│       │   └── SpotSourceAdapter.java # FindSpotsUseCase.findComparisonTargets を写す
│       └── conditions/
│           ├── package-info.java      # @Adapter（修飾なし。理由は spots と同じ）
│           └── ConditionsSourceAdapter.java # MarineConditionsUseCase.get を写し、例外を「取得できなかった」にする
└── config/
    ├── ComparisonConfig.java          # ユースケースの Bean、ナビゲーションの「比較」
    └── ComparisonProperties.java      # @ConfigurationProperties("letsgofishing.comparison")、起動時に検証
```

```
src/main/resources/
├── templates/comparison/
│   ├── page.html                      # 枠: 選択の操作、無効だった項目の告知、参考値の表示、一覧の後からの読み込み
│   └── fragments/
│       ├── table.html                 # 一覧: 行、セル、行の警告、表示していない件数、0 件の案内、出典
│       └── cell.html                  # 1 セルと、その詳細（Popover）
└── i18n/comparison.properties         # 画面の文言、天気の表示名、警告と根拠の文

src/test/java/com/letsgofishing/comparison/
├── domain/        # 各ドメインの部品の単体テスト
├── application/   # CompareSpotsServiceTest（出力 port のフェイク）
├── adapter/in/web/   # ComparisonControllerTest（@WebMvcTest）、ComparisonMessagesTest
├── adapter/out/   # SpotSourceAdapterTest、ConditionsSourceAdapterTest
├── config/        # ComparisonPropertiesTest
└── ComparisonApplicationIntegrationTest.java

src/e2eTest/java/com/letsgofishing/comparison/
└── ComparisonE2ETest.java             # 枠 → 一覧の読み込み、切り替えと URL、詳細
```

### 変更するファイル
- `src/main/resources/application.yml` — `spring.messages.basename` に `i18n/comparison` を足す。`spring.config.import: optional:file:./config/comparison.yml` を足す。`letsgofishing.comparison.*` の既定値（下の「config」）を足す
- `src/main/resources/static/css/app.css` — 一覧、スコアの色の区分、最も高い時間帯の強調、行の警告、詳細の Popover のスタイル
- `src/test/java/com/letsgofishing/ModularityTest.java` — comparison の許可する依存（`core`・`spots::query`・`conditions::query`）の検査を足す
- `docs/glossary/comparison.yaml` — `module`・`scope` と、下の「用語集の差分」の `en`・`code`（実装のタスクで、コードと同じ変更で書く）。`./gradlew generateGlossaryDocs` で生成し直す
- `docs/architecture/generated/` — `./gradlew architectureDocs` で生成し直す（ADR-0018）
- `docs/README.md` — `docs/operations/comparison-settings.md` へのリンクを足す
- `.kiro/steering/error-handling.md` — 「一部だけの失敗」に、釣り場ごとの取得の失敗（想定外の例外を含む）を行の表示にすることを足す
- `.gitignore` — 運用者の設定ファイルの場所（`/config/`）を追跡から外す

### 改訂（#30、要件 9.6）で変更するファイル
新しいファイルは作らない。
- `src/main/java/com/letsgofishing/comparison/domain/TimeSlotSelector.java` — 日中に列があるかの判定 `hasDaytimeSlot` を足し、`select` と同じ候補・同じ日中の判定を使う
- `src/main/java/com/letsgofishing/comparison/domain/DisplaySettings.java` — 不変条件に「どの表示間隔でも日中に列がある」を足す
- `src/main/java/com/letsgofishing/comparison/config/ComparisonProperties.java` — `Display` に関係の検査 `isDaytimeSlotForEveryInterval` を足す
- `src/test/java/com/letsgofishing/comparison/domain/TimeSlotSelectorTest.java`、`DisplaySettingsTest.java`、`src/test/java/com/letsgofishing/comparison/config/ComparisonPropertiesTest.java` — 下の「テスト戦略」の項目を足す
- `docs/operations/comparison-settings.md` — キーの表の `display.daytime-end` の検証と、項目どうしの関係の検査の表に 1 行足す

### 改訂（風・方位）で足す・変えるファイル
Java のパスは `src/main/java/com/letsgofishing/comparison/` からの相対で示す。

**足すファイル**
- `AdoptedBearing.java`、`WindDangerLevel.java`、`WindDanger.java` — 公開 API の型（下の「comparison の公開 API」）
- `domain/WindSideSelector.java`、`domain/WindDangerScale.java`、`domain/ApparentTemperatureRule.java` — 下の「comparison の domain」

**変えるファイル**
- `HourlyValues.java` — 気温 `temperatureC` を足す
- `CellConditions.java` — 採用した方位、危険度、体感温度を足す
- `SpotRow.java` — `Compared` に海側の方位の並びを足す（画面が「2 つ以上のときだけ併記する」を決めるため）
- `Judgement.java` — `WindSpeed` に危険度と最大瞬間風速、`WindDirection` に採用した方位と点数の理由を足す
- `ScoringItem.java` — `WIND_SPEED` の説明を危険度の段階ごとの点数に変える（値・順は変えない）
- `domain/ScoringParameters.java` — `windSpeedMs`（`ThresholdScale`）を `windDanger`（`WindDangerScale`）に置き換え、`WindDirectionScoring` に強い追い風の風速と点数を足す
- `domain/ReferenceScorer.java` — `ScoringInput` を方位の並びにし、風速・風向の項目を `WindDangerScale`・`WindSideSelector` で採点する
- `domain/ComparisonAssembler.java` — セルの風向の関係を `WindSideSelector` から取り、危険度と体感温度をセルに入れる。行に方位の並びを入れる
- `domain/ComparedSpot.java` — `seawardBearingDeg` を `seawardBearingsDeg`（`List<Integer>`）に変える
- `application/CompareSpotsService.java` — `ComparisonAssembler` の作り方（`WindRelationRule` を渡さない）だけを変える
- `adapter/out/spots/SpotSourceAdapter.java` — `SpotView#seawardBearingsDeg()` を写す（移行用の `seawardBearingDeg()` を呼ばない）
- `adapter/out/conditions/ConditionsSourceAdapter.java` — `HourlyConditions#temperatureC` を写す
- `config/ComparisonProperties.java` — `Scoring.windSpeed` を `windDanger` に置き換え、`WindDirection` に強い追い風のキーと検査を足す
- `src/main/resources/application.yml` — `scoring.wind-speed` を消し、`scoring.wind-danger` と強い追い風の既定値を足す
- `src/main/resources/templates/comparison/fragments/cell.html` — セルと詳細に危険度・体感温度・気温・採用した方位、根拠の新しい説明
- `src/main/resources/i18n/comparison.properties` — 危険度の段階名・海面の様子・判断の目安、体感温度、採用した方位、強い追い風、引き上げの文言
- `src/main/resources/static/css/app.css` — 危険度の段階の色の区分（段階名を常に併記する）
- テスト: `domain/` の `WindSideSelectorTest`・`WindDangerScaleTest`・`ApparentTemperatureRuleTest`（足す）、`ReferenceScorerTest`・`ComparisonAssemblerTest`・`ScoringParametersTest`、`adapter/out/` の 2 つ、`ComparisonControllerTest`、`ComparisonMessagesTest`、`ComparisonPropertiesTest`、`ComparisonE2ETest`、テスト用の条件データの組み立て（気温を足す）
- `docs/glossary/comparison.yaml` — 下の「用語集の差分」の（風・方位）の行。`./gradlew generateGlossaryDocs` で生成し直す
- `docs/operations/comparison-settings.md` — キーの表・設定の例・起動時のエラーの例・環境変数の例の `wind-speed` を `wind-danger` に置き換え、強い追い風のキーと関係の検査、既存の運用者の設定の書き換え方を書く

## システムの流れ

### 比較画面を開いて一覧を読み込む

```mermaid
sequenceDiagram
    participant B as ブラウザ
    participant W as ComparisonController
    participant S as CompareSpotsService
    participant SP as SpotSource
    participant CS as ConditionsSource
    participant A as ComparisonAssembler

    B->>W: GET /comparison?date&interval&range
    W->>S: resolveSelection(input)
    W-->>B: 枠（選択の操作、無効の告知、読み込み中）
    B->>W: GET /comparison/table?date&interval&range（hx-trigger load）
    W->>S: resolveSelection(input)
    W->>S: compare(selection)
    S->>SP: findComparisonTargets()
    par 釣り場ごと（同時に上限まで）
        S->>CS: find(location, stationCode, 初日, 最終日)
    end
    S->>A: assemble(spot, lookup, selection, timeSlots)
    W-->>B: 一覧の部分 HTML と HX-Replace-Url
```

- 枠は上流を呼ばずに返す（要件 11.1）。一覧は枠の中の要素が `hx-trigger="load"` で取りに来る。切り替えの操作（`change`）も同じ `/comparison/table` を呼び、一覧の要素だけを差し替える（要件 2.7）
- 一覧の応答には `HX-Replace-Url: /comparison?date=…&interval=…&range=…`（解釈した後の値）を付け、ページの URL に反映する。履歴は増やさない（要件 2.7、2.8）
- 条件データの要求の期間は、選んだ日付ではなく比較できる日付の 4 日（`selection.comparableDates()` の初日〜最終日）。日付を切り替えても同じ要求になり、conditions の保存結果で応答される（要件 11.3）
- 釣り場ごとの要求は仮想スレッドで並行に行い、`Semaphore` で同時数を「同時に要求する釣り場数の上限」以下に抑える（要件 11.2）。1 つの釣り場の失敗は、その行の「取得できなかった」になる（要件 7.4）

### 参考スコアの算出（1 釣り場・1 時刻）

```mermaid
flowchart TB
    Start[時刻の条件] --> AllMissing{風速と有義波高と降水量がすべて欠けている}
    AllMissing -->|はい| NotScorable[算出不可]
    AllMissing -->|いいえ| Items[採点項目ごとに判定]
    Items --> Missing{判定に必要な値が欠けている}
    Missing -->|はい| NoData[0 点 データなし]
    Missing -->|いいえ| Points[しきい値 重み 前後の時間で点数]
    NoData --> Sum[基準点と全項目の合計]
    Points --> Sum
    Sum --> Clamp[0 から 100 に収める]
    Clamp --> Scored[参考スコア 欠けの印 収めたか]
```

- 採点項目は固定の順（風速、風向、有義波高、降水量、潮が動く時間帯、潮回り、まずめ）で根拠に並べる。同じ点数の比較もこの順で決める（要件 5.11、6.2）
- 範囲に収める前の合計（基準点 + 各項目の点数）を根拠と一緒に返し、収めたかどうかを示す（要件 6.4）

### （風・方位）風速と風向の 2 項目

```mermaid
flowchart TB
    Values[風速 最大瞬間風速 風向] --> HasSpeed{風速がある}
    HasSpeed -->|いいえ| SpeedNoData[風速の項目はデータなし 危険度なし]
    HasSpeed -->|はい| LevelBySpeed[風速による段階]
    LevelBySpeed --> HasGust{最大瞬間風速がある}
    HasGust -->|はい| LevelByGust[最大瞬間風速による段階]
    HasGust -->|いいえ| Danger[危険度]
    LevelByGust --> Higher[高いほうを採る]
    Higher --> Danger
    Danger --> SpeedPoints[段階ごとの点数]
    Values --> HasDirection{風向がある}
    HasDirection -->|いいえ| DirNoData[関係なし 風向の項目はデータなし]
    HasDirection -->|はい| EachBearing[方位ごとに関係と点数]
    EachBearing --> Adopt[点数 関係 値の順で採用した方位]
    Adopt --> DirPoints[採用した方位の点数だけを風向の項目に]
```

- 方位ごとの点数: 風速が下限未満なら 0、風速が強い追い風の風速以上の追い風は強い追い風の点数 × 重み、それ以外は向かい風・追い風の点数 × 重み、横風は 0（要件 5.3〜5.5、5.12）
- 採用の順: 点数の高い順 → 追い風・横風・向かい風の順 → 値の小さい方位（要件 5.13）。風速が欠けていても風向があれば、全方位を 0 点として同じ順で採用した方位を決め、セルの関係の表示に使う（3.2。風向の項目はデータなし）
- セルの関係の表示と根拠は、同じ `WindSideSelector` の結果を使うので食い違わない

## 要件のトレーサビリティ

| 要件 | 概要 | コンポーネント | インターフェース | 流れ |
|---|---|---|---|---|
| 1.1 | 比較対象を名前順に 1 行ずつ | SpotSourceAdapter、CompareSpotsService | `SpotSource.findComparisonTargets` | 比較画面を開く |
| 1.2 | 名前と種別 | ComparisonAssembler、table.html | `SpotRow.spotName`、`spotType` | – |
| 1.3 | 比較対象が 0 件 | table.html | `ComparisonTable.rows` が空で `hiddenSpotCount = 0` | – |
| 1.4 | 表示上限と残りの件数 | CompareSpotsService、DisplaySettings | `ComparisonTable.hiddenSpotCount` | – |
| 1.5 | ナビゲーションのリンク | ComparisonConfig | `NavigationItem("比較", "/comparison", 20)` | – |
| 1.6 | 釣り場を変えない | SpotSource、ComparisonController | 読み取りの port だけ、変更の操作なし | – |
| 2.1 | 今日〜3 日後の 4 日、1 日分 | ComparableDates、page.html | `Selection.comparableDates` | – |
| 2.2 | 既定は翌日 | ComparableDates、SelectionResolver | `ComparableDates.defaultDate` | – |
| 2.3 | 時刻順の列 | TimeSlotSelector | `ComparisonTable.timeSlots` | – |
| 2.4 | 表示間隔 | TimeSlotSelector | `TimeInterval` | – |
| 2.5 | 表示範囲 | TimeSlotSelector | `TimeRange` | – |
| 2.6 | 日中の開始・終了の設定 | ComparisonProperties、DisplaySettings | `display.daytime-start`、`daytime-end` | – |
| 2.7 | 一覧だけの更新と URL への反映 | page.html、ComparisonController | `hx-get`・`hx-target`、`HX-Replace-Url` | 比較画面を開く |
| 2.8 | URL で開く | ComparisonController、SelectionResolver | `GET /comparison?date&interval&range` | 比較画面を開く |
| 2.9 | 不正な値を既定値に置き換えて告知 | SelectionResolver、page.html、table.html | `Selection.invalidFields` | – |
| 3.1 | セルの条件値（危険度・体感温度を含む） | ComparisonAssembler、CompassPoint、TideMovementRule、WindDangerScale、ApparentTemperatureRule、cell.html | `CellConditions` | – |
| 3.2 | 風向の関係と、方位が 2 つ以上なら採用した方位 | WindSideSelector、WindRelationRule、cell.html | `CellConditions.windRelation`・`adoptedBearing`、`SpotRow.Compared.seawardBearingsDeg` | 風速と風向の 2 項目 |
| 3.3 | 天気の表示名 | comparison.properties、cell.html | `comparison.weather-code.<コード>` | – |
| 3.4 | 表示名がなければ数値 | cell.html | `#messages.msgOrNull` | – |
| 3.5 | 日の出入り、潮回り、満干の時刻 | ComparisonAssembler、table.html | `DaySummary` | – |
| 3.6 | セルの詳細（気温を含む） | cell.html | `<button popovertarget>`、`<div popover>`、`HourlyValues.temperatureC` | – |
| 3.7 | 欠けた値は「—」 | cell.html、table.html | `null` を「—」に | – |
| 4.1 | 基準面の併記 | ComparisonAssembler、table.html、cell.html | `DaySummary.tideDatum` | – |
| 4.2 | 気象庁の潮位はそのまま、または相対の動き | TideMovementRule、cell.html | `HourlyValues.tideCm`、`TideMovement` | – |
| 4.3 | 代替値とその理由、満干は推定 | ComparisonAssembler、table.html | `RowNotice.TideFallback`、`DaySummary.tideEventsEstimated` | – |
| 4.4 | 気象庁と代替を同じグラフにしない | 画面全体 | グラフを作らない | – |
| 4.5 | 釣り場間で潮位を比べない | 画面全体 | グラフ・順位付けを作らない | – |
| 4.6 | 潮汐データなし | ComparisonAssembler、table.html | `RowNotice.NoTideData` | – |
| 5.1 | 0〜100 の整数のスコア | ReferenceScorer | `ReferenceScore.Scored.score` | 参考スコアの算出 |
| 5.2 | 風速を危険度の段階ごとの点数で | ReferenceScorer、WindDangerScale | `scoring.wind-danger.points`、`Judgement.WindSpeed` | 風速と風向の 2 項目 |
| 5.3 | 風向と海側の方位 | ReferenceScorer、WindSideSelector、WindRelationRule | `Judgement.WindDirection` | 風速と風向の 2 項目 |
| 5.4 | 種別ごとの重み | ReferenceScorer、ScoringParameters | `scoring.wind-direction.spot-type-weights` | – |
| 5.5 | 風速の下限未満は風向で採点しない | ReferenceScorer | `scoring.wind-direction.min-wind-speed-ms` | – |
| 5.6 | 有義波高（種別ごと） | ReferenceScorer、ThresholdScale | `scoring.wave-height` | – |
| 5.7 | 降水量 | ReferenceScorer、ThresholdScale | `scoring.precipitation` | – |
| 5.8 | 潮が動く時間帯 | ReferenceScorer、NearestTime | `scoring.moving-tide` | – |
| 5.9 | 潮回りごとの点数 | ReferenceScorer | `scoring.tide-phase-points` | – |
| 5.10 | 朝まずめ・夕まずめ | ReferenceScorer、NearestTime | `scoring.mazume` | – |
| 5.11 | 同じ入力から同じ結果 | ReferenceScorer、WindSideSelector | 純粋な関数、固定の項目の順、`Math.round`、採用した方位の決まった順 | – |
| 5.12 | 強い追い風は減点 | WindSideSelector、ScoringParameters | `scoring.wind-direction.strong-tail-wind-ms`・`strong-tail-wind-points`、`WindPointsReason.STRONG_TAILWIND` | 風速と風向の 2 項目 |
| 5.13 | 方位ごとに判定し最も良い方位を採用 | WindSideSelector | `WindSideSelector.select`、`WindSide` | 風速と風向の 2 項目 |
| 5.14 | 採用した方位の点数だけを使う | ReferenceScorer | `ScoreBasis(WIND_DIRECTION)` は 1 つ | 風速と風向の 2 項目 |
| 6.1 | 参考値であることの表示 | page.html、table.html | – | – |
| 6.2 | 最大の加点・減点の項目名 | ReferenceScore、cell.html | `Scored.topPlus`、`topMinus` | – |
| 6.3 | 項目ごとの根拠 | ScoreBasis、Judgement、cell.html | `Scored.bases` | – |
| 6.4 | 合計の一致と範囲に収めたこと | ReferenceScorer、cell.html | `Scored.unclampedTotal`、`clamped` | 参考スコアの算出 |
| 6.5 | 色だけでなく数値 | cell.html、app.css | スコアの数値と色の区分 | – |
| 6.6 | 行で最も高い時間帯の強調 | ComparisonAssembler | `Cell.best` | – |
| 6.7 | 風向の根拠に採用した方位 | Judgement、cell.html | `Judgement.WindDirection.adoptedBearing` | – |
| 6.8 | 風速の根拠に段階名と引き上げ | Judgement、cell.html | `Judgement.WindSpeed.danger`・`windGustMs`、`WindDanger.raisedByGust` | – |
| 7.1 | 欠けた項目はデータなし | ReferenceScorer | `Judgement.NoData` | 参考スコアの算出 |
| 7.2 | 欠けの印 | ReferenceScorer、cell.html | `Scored.partial` | 参考スコアの算出 |
| 7.3 | 算出不可 | ReferenceScorer、cell.html | `ReferenceScore.NotScorable` | 参考スコアの算出 |
| 7.4 | 釣り場ごとの取得の失敗 | ConditionsSourceAdapter、CompareSpotsService | `ConditionsLookup.Unavailable`、`SpotRow.Unavailable` | 比較画面を開く |
| 8.1 | 遠方の予報地点と距離 | ComparisonAssembler | `RowNotice.FarForecastPoint` | – |
| 8.2 | 波高の根拠に予報地点が遠いこと | ReferenceScorer | `Judgement.WaveHeight.farForecastPoint` | – |
| 8.3 | 欠けているデータの種類 | ComparisonAssembler | `RowNotice.MissingData` | – |
| 8.4 | 古いデータと取得時刻 | ComparisonAssembler | `RowNotice.StaleData` | – |
| 9.1 | 採点パラメータの設定（危険度、強い追い風を含む） | ComparisonProperties、ScoringParameters | `letsgofishing.comparison.scoring.*` | – |
| 9.2 | 表示の設定 | ComparisonProperties、DisplaySettings | `letsgofishing.comparison.display.*` | – |
| 9.3 | 同梱の既定の設定 | application.yml | `letsgofishing.comparison.*` の既定値 | – |
| 9.4 | 不正な設定は起動時にエラー | ComparisonProperties | `@Validated`、`@AssertTrue` | – |
| 9.5 | 再起動で反映 | application.yml | `spring.config.import: optional:file:./config/comparison.yml` | – |
| 9.6 | 日中に列がない設定は起動時にエラー | ComparisonProperties、TimeSlotSelector、DisplaySettings | `Display.isDaytimeSlotForEveryInterval`、`TimeSlotSelector.hasDaytimeSlot` | – |
| 10.1 | 一覧の近くの出典（重複なし） | CompareSpotsService、table.html | `ComparisonTable.attributions` | – |
| 10.2 | フッターの出典を省かない | layout.html（core） | 共通レイアウトをそのまま使う | – |
| 11.1 | 枠を先に出し読み込み中を示す | ComparisonController、page.html | `hx-trigger="load"`、`.htmx-indicator` | 比較画面を開く |
| 11.2 | 並行に要求し同時数を抑える | CompareSpotsService | 仮想スレッド、`Semaphore` | 比較画面を開く |
| 11.3 | 1 回の表示につき 1 釣り場 1 回 | CompareSpotsService | 期間は比較できる日付の 4 日で固定 | 比較画面を開く |
| 11.4 | 読み込みの失敗と再読み込み | htmx-setup.js・error-panel（core）、page.html | 一覧の要素を差し替え先にする | – |
| 12.1 | 危険度の 5 段階 | WindDangerLevel | 列挙の宣言の順が段階の低い順 | – |
| 12.2 | 風速による段階 | WindDangerScale | `scoring.wind-danger.<段階>.wind-speed-ms` | 風速と風向の 2 項目 |
| 12.3 | 最大瞬間風速による段階と高いほう | WindDangerScale | `scoring.wind-danger.<段階>.gust-ms`、`WindDanger.level` | 風速と風向の 2 項目 |
| 12.4 | 最大瞬間風速が欠けたら風速だけ | WindDangerScale | `WindDanger.byGust` が null | 風速と風向の 2 項目 |
| 12.5 | 風速が欠けたら判定しない | ComparisonAssembler、ReferenceScorer、cell.html | `CellConditions.windDanger` が null、`Judgement.NoData` | 風速と風向の 2 項目 |
| 12.6 | 詳細に海面の様子と判断の目安 | cell.html、comparison.properties | `comparison.wind-danger.<段階>.sea`・`.advice` | – |
| 12.7 | 色だけでなく段階名 | cell.html、app.css | 段階名の文字と色の区分 | – |
| 13.1 | 体感温度 = 気温 − 風速 | ApparentTemperatureRule | `ApparentTemperatureRule.celsius` | – |
| 13.2 | 整数の ℃ で表示（四捨五入） | ApparentTemperatureRule、cell.html | `CellConditions.apparentTemperatureC`（`Integer`） | – |
| 13.3 | 詳細に気温と体感温度、目安であること | cell.html | `HourlyValues.temperatureC`、`comparison.detail.apparent-temperature.note` | – |
| 13.4 | 気温か風速が欠けたら「—」 | ApparentTemperatureRule、cell.html | `null` を「—」に | – |
| 13.5 | 採点に使わない | ReferenceScorer | `ScoringInput` に体感温度・気温を渡さない、`ScoringItem` に項目を足さない | – |

## コンポーネントとインターフェース

| コンポーネント | 層 | 役割 | 要件 | 主な依存 | 契約 |
|---|---|---|---|---|---|
| CompareSpotsUseCase | 公開 API | 選択の解釈と比較一覧の提供 | 1.1〜1.4、2.1〜2.9、11.2、11.3 | – | Service |
| SelectionResolver・ComparableDates | domain | 選択の解釈、比較できる日付 | 2.1、2.2、2.8、2.9 | – | Service |
| TimeSlotSelector | domain | 列にする時刻、日中に列があるかの判定 | 2.3〜2.6、9.6 | DisplaySettings (P0) | Service |
| WindRelationRule | domain | 風向と海側の方位の関係 | 3.2、5.3 | – | Service |
| TideMovementRule | domain | 潮位の動き（上げ・下げ、満干の前後） | 3.1、4.2 | NearestTime | Service |
| NearestTime | domain | 前後の時間内で最も近い時刻 | 4.2、5.8、5.10 | – | Service |
| WindSideSelector | domain | （風・方位）方位ごとの関係と点数、採用した方位 | 3.2、5.3〜5.5、5.12〜5.14 | WindRelationRule (P0)、ScoringParameters (P0) | Service |
| WindDangerScale | domain | （風・方位）危険度の判定と段階ごとの点数 | 5.2、12.1〜12.4 | – | Service |
| ApparentTemperatureRule | domain | （風・方位）体感温度 | 13.1、13.2、13.4 | – | Service |
| ReferenceScorer | domain | 参考スコアと根拠 | 5.1〜5.14、6.2〜6.4、6.7、6.8、7.1〜7.3、8.2、12.5、13.5 | ScoringParameters (P0)、WindSideSelector (P0) | Service |
| ComparisonAssembler | domain | 1 釣り場の行の組み立て | 1.2、3.1、3.2、3.5、4.1、4.3、4.6、6.6、8.1、8.3、8.4、12.5、13.1 | 上の domain の部品 (P0) | Service |
| CompareSpotsService | application | 釣り場と条件を集め、行を組み立てる | 1.1、1.3、1.4、7.4、10.1、11.2、11.3 | SpotSource (P0)、ConditionsSource (P0) | Service |
| SpotSourceAdapter | adapter/out | spots から比較対象を写す | 1.1、1.6 | FindSpotsUseCase (P0) | Service |
| ConditionsSourceAdapter | adapter/out | conditions から条件データを写す | 7.4、全般 | MarineConditionsUseCase (P0) | Service |
| ComparisonController | adapter/in/web | 枠と一覧の部分 HTML | 1.3〜1.6、2.7〜2.9、3.3〜3.7、4.1〜4.6、6.1、6.5、8.x、10.1、11.1、11.4 | CompareSpotsUseCase (P0) | API |
| ComparisonProperties・ComparisonConfig | config | 設定の検証と組み立て、ナビゲーション | 1.5、2.6、9.1〜9.6 | TimeSlotSelector (P1) | State |

### comparison の公開 API

#### CompareSpotsUseCase

| 項目 | 内容 |
|---|---|
| 役割 | 自分の Web アダプタに、選択の解釈と比較一覧を提供する |
| 要件 | 1.1〜1.4、2.1〜2.9、7.4、10.1、11.2、11.3 |

**責務と制約**
- `resolveSelection` は上流を呼ばない。例外を投げず、不正な項目は既定値に置き換えて `invalidFields` に入れる
- `compare` は比較対象を名前順のまま、表示上限までに絞る。1 釣り場の失敗は `SpotRow.Unavailable` にし、例外にしない。spots の読み取りの失敗（DB の接続断）は想定外として例外のまま上げる
- 結果は不変の `record` と変更できない `List` で返す

**契約**: Service [x] / API [ ] / Event [ ] / Batch [ ] / State [ ]

##### サービスのインターフェース
```java
package com.letsgofishing.comparison;

@PrimaryPort
public interface CompareSpotsUseCase {
    /** URL の選択を解釈する。比較できる日付の外の日付、読めない値は既定値に置き換える（要件 2.1、2.2、2.8、2.9）。 */
    Selection resolveSelection(SelectionInput input);

    /** 比較対象の釣り場ごとに条件データを 1 回ずつ要求し、選択の日付・時間帯で一覧を組み立てる（要件 1、3〜8、10.1、11.2、11.3）。 */
    ComparisonTable compare(Selection selection);
}

public record SelectionInput(@Nullable String date, @Nullable String interval, @Nullable String range) {}

public record Selection(
        LocalDate date,                    // 比較する日付（Asia/Tokyo）
        TimeInterval interval,
        TimeRange range,
        List<LocalDate> comparableDates,   // 今日〜3 日後の 4 日、昇順
        Set<SelectionField> invalidFields) // 既定値に置き換えた項目。なければ空
{}

public enum TimeInterval {
    HOURLY("1h", 1), EVERY_THREE_HOURS("3h", 3);   // URL の値、時間
    public String id(); public int hours();
}

public enum TimeRange { ALL_DAY("all"), DAYTIME("daytime"); public String id(); }

public enum SelectionField { DATE, INTERVAL, RANGE }
```
- URL の値: `date` は ISO の日付（`2026-12-21`）、`interval` は `1h`・`3h`、`range` は `all`・`daytime`。項目がない（`null`・空）ときも既定値にするが、`invalidFields` には入れない（指定がないのは誤りではない）
- 既定値: 日付は翌日、表示間隔は `HOURLY`、表示範囲は `DAYTIME`

##### 比較一覧の型
```java
public record ComparisonTable(
        Selection selection,
        List<ZonedDateTime> timeSlots,     // 列の時刻（Asia/Tokyo）、昇順
        List<SpotRow> rows,                // 名前順、表示上限まで
        int hiddenSpotCount,               // 表示上限を超えて表示していない件数（要件 1.4）
        List<Attribution> attributions)    // 比較できた行の出典の和、最初に現れた順、重複なし（要件 10.1）
{}

public sealed interface SpotRow {
    String spotName();
    SpotType spotType();

    record Compared(
            String spotName, SpotType spotType,
            List<Integer> seawardBearingsDeg,  // （風・方位）海側の方位の並び（1〜4 つ、値の小さい順）。画面は 2 つ以上のときだけ採用した方位を併記する（要件 3.2、6.7）
            DaySummary day,
            List<Cell> cells,              // timeSlots と同じ並び
            List<RowNotice> notices)       // 行の警告、下の順
            implements SpotRow {}

    record Unavailable(String spotName, SpotType spotType) implements SpotRow {}  // 要件 7.4
}

public record DaySummary(
        @Nullable ZonedDateTime sunrise,
        @Nullable ZonedDateTime sunset,
        TidePhase tidePhase,
        @Nullable TideDatum tideDatum,     // 潮汐データがなければ null（要件 4.1、4.6）
        List<TideEvent> highTides,         // 選んだ日付の満潮、時刻の昇順
        List<TideEvent> lowTides,
        boolean tideEventsEstimated)       // 代替の潮位の極値から推定したなら true（要件 4.3）
{}

public record Cell(
        ZonedDateTime time,
        CellConditions conditions,
        ReferenceScore score,
        boolean best)                      // 行の中で表示している時間帯のうち最も高いスコア（同点はすべて）
{}

public record CellConditions(
        HourlyValues values,               // 値なしは null（「—」で出す）
        @Nullable CompassPoint windCompassPoint,
        @Nullable WindRelation windRelation,     // 採用した方位との関係。風向がなければ null
        @Nullable AdoptedBearing adoptedBearing, // （風・方位）採用した方位。風向がなければ null（要件 3.2、5.13）
        @Nullable WindDanger windDanger,         // （風・方位）風速がなければ null（要件 12.5）
        @Nullable Integer apparentTemperatureC,  // （風・方位）体感温度（℃、整数）。気温か風速がなければ null（要件 13.2、13.4）
        @Nullable TideMovement tideMovement)
{}

public record HourlyValues(
        ZonedDateTime time,
        @Nullable Double windSpeedMs, @Nullable Double windDirectionDeg, @Nullable Double windGustMs,
        @Nullable Double precipitationMm, @Nullable Integer weatherCode,
        @Nullable Double temperatureC,     // （風・方位）気温（℃）。conditions の HourlyConditions#temperatureC の写し
        @Nullable Double waveHeightM, @Nullable Double waveDirectionDeg, @Nullable Double wavePeriodS,
        @Nullable Double swellWaveHeightM, @Nullable Double swellWaveDirectionDeg, @Nullable Double swellWavePeriodS,
        @Nullable Double tideCm)           // 基準面は DaySummary.tideDatum
{}

// （風・方位）採用した方位。度は釣り場の海側の方位のどれか、16 方位はその名前（例: 270° → W「西」）
public record AdoptedBearing(int bearingDeg, CompassPoint compassPoint) {}

// （風・方位）風速の危険度。宣言の順が低い段階から高い段階（要件 12.1）。比較は ordinal で行う
public enum WindDangerLevel {
    SAFE,           // 安全・快適
    FISHING_LIMIT,  // 釣行の目安上限
    CAUTION,        // 注意・判断の分かれ目
    WARNING,        // 要警戒・撤収検討
    EXTREME         // 極めて危険・即中止
}

// （風・方位）判定した危険度（要件 12.2〜12.4）
public record WindDanger(
        WindDangerLevel level,             // 採った段階 = byWindSpeed と byGust の高いほう
        WindDangerLevel byWindSpeed,
        @Nullable WindDangerLevel byGust)  // 最大瞬間風速がなければ null
{
    public boolean raisedByGust();         // byGust が byWindSpeed より高い（要件 6.8）
}

public enum CompassPoint { N, NNE, NE, ENE, E, ESE, SE, SSE, S, SSW, SW, WSW, W, WNW, NW, NNW;
    public static CompassPoint fromDegrees(double deg); }   // 22.5° ごと、境目は時計回りの側（11.25 → NNE）

public enum WindRelation { HEADWIND, TAILWIND, CROSSWIND }      // 向かい風・追い風・横風
public enum TideMovement { RISING, FALLING, NEAR_HIGH, NEAR_LOW } // 上げ・下げ・満潮付近・干潮付近
```

##### 参考スコアと根拠の型
```java
public sealed interface ReferenceScore {
    record Scored(
            int score,                     // 0〜100（要件 5.1）
            int baseScore,
            int unclampedTotal,            // baseScore + 各項目の点数（要件 6.4）
            boolean clamped,               // 0〜100 に収めたなら true
            boolean partial,               // 1 つ以上の項目がデータなし（要件 7.2）
            List<ScoreBasis> bases)        // ScoringItem の順に 7 項目
            implements ReferenceScore {
        public Optional<ScoreBasis> topPlus();   // 点数が正で最大の項目。同点は項目の順で先のもの（要件 6.2）
        public Optional<ScoreBasis> topMinus();  // 点数が負で最小の項目
    }

    record NotScorable() implements ReferenceScore {}  // 風速・有義波高・降水量がすべて欠けている（要件 7.3）
}

public record ScoreBasis(ScoringItem item, int points, Judgement judgement) {}

public enum ScoringItem { WIND_SPEED, WIND_DIRECTION, WAVE_HEIGHT, PRECIPITATION, MOVING_TIDE, TIDE_PHASE, MAZUME }

public sealed interface Judgement {
    record NoData() implements Judgement {}                                   // 要件 7.1
    record WindSpeed(double windSpeedMs, @Nullable Double windGustMs,
                     WindDanger danger) implements Judgement {}               // （風・方位）要件 5.2、6.8
    record WindDirection(WindRelation relation, double windSpeedMs, SpotType spotType,
                         AdoptedBearing adoptedBearing,                       // （風・方位）要件 6.7
                         WindPointsReason reason) implements Judgement {}     // （風・方位）点数の決め方
    enum WindPointsReason {
        RELATION,              // 関係ごとの点数 × 重み（横風は 0）（要件 5.3、5.4）
        BELOW_MIN_WIND_SPEED,  // 風速が下限未満で 0 点（要件 5.5）
        STRONG_TAILWIND        // 強い追い風の点数 × 重み（要件 5.12）
    }
    record WaveHeight(double waveHeightM, SpotType spotType,
                      boolean farForecastPoint) implements Judgement {}       // 要件 8.2
    record Precipitation(double precipitationMm) implements Judgement {}
    record MovingTide(@Nullable TideEvent nearest, boolean nearestIsHigh,
                      boolean estimated) implements Judgement {}              // nearest が null なら前後の時間の外
    record TidePhaseOfDay(TidePhase tidePhase) implements Judgement {}
    record Mazume(@Nullable ZonedDateTime sunrise, @Nullable ZonedDateTime sunset,
                  boolean morning, boolean evening) implements Judgement {}
}
```
- 画面は `Judgement` から判定の説明を作る（例: 向かい風・6.2 m/s・磯・関係ごとの点数 → 「向かい風 6.2 m/s（磯）」）
- （風・方位）`WindDirection` の `belowMinWindSpeed`（真偽値）は `reason` に置き換える。下限未満と強い追い風は同時に起こらない（強い追い風の風速は下限以上、設定の検査）ので、2 つの真偽値を並べずに 1 つの列挙で表す
- （風・方位）根拠の説明の例: 方位が 2 つ以上なら「追い風 4.1 m/s（磯・西 270°）」（要件 6.7）、強い追い風なら「強い追い風 9.0 m/s（磯・西 270°）。海側へ押し出される危険のため減点」、引き上げなら「要警戒・撤収検討 6.2 m/s（最大瞬間風速 10.4 m/s で引き上げ）」（要件 6.8）

##### 行の警告と写しの型
```java
public sealed interface RowNotice {
    record FarForecastPoint(double distanceKm) implements RowNotice {}            // 要件 8.1
    record MissingData(DataKind kind) implements RowNotice {}                     // 要件 8.3（潮汐は NoTideData）
    record StaleData(DataKind kind, ZonedDateTime fetchedAt) implements RowNotice {} // 要件 8.4
    record TideFallback(@Nullable SourceProblem reason) implements RowNotice {}   // 要件 4.3
    record NoTideData() implements RowNotice {}                                   // 要件 4.6
}

public enum DataKind { WEATHER, WAVES, TIDE }   // 気象（風・降水・天気）・波・潮汐

// 上流の写し（同じ概念に同じ英語名。写すのは adapter/out だけ）
public enum SpotType { BREAKWATER, ROCKY, SURF }
public enum TidePhase { OOSHIO, NAKASHIO, KOSHIO, NAGASHIO, WAKASHIO }
public enum TideDatum { TIDE_TABLE_DATUM, MEAN_SEA_LEVEL }
public enum SourceProblem { TIMEOUT, RATE_LIMITED, UPSTREAM_ERROR, MALFORMED_RESPONSE,
                            BACKING_OFF, NO_STATION_NEARBY, NOT_PUBLISHED, INCOMPLETE_TABLE }
public record TideEvent(ZonedDateTime time, double tideCm) {}
public record Attribution(String text, URI link, @Nullable String license) {}
```
- 行の警告の順: `FarForecastPoint` → `MissingData`（気象・波の順）→ `NoTideData` → `TideFallback` → `StaleData`（気象・波・潮汐の順）

### comparison の domain

#### SelectionResolver・ComparableDates

| 項目 | 内容 |
|---|---|
| 役割 | URL の選択を解釈し、比較できる日付と既定値を決める |
| 要件 | 2.1、2.2、2.8、2.9 |

- `ComparableDates.startingOn(LocalDate today)`: 今日〜3 日後の 4 日。`defaultDate()` は翌日。`contains(date)`
- `SelectionResolver.resolve(SelectionInput, LocalDate today) → Selection`: 日付は `LocalDate.parse`（ISO）で読めない・比較できる日付の外なら `DATE` を無効にして翌日。表示間隔・表示範囲は `id` と完全一致（大文字・小文字を区別する）しなければ無効にして既定値
- 今日は Service が `Clock`（Asia/Tokyo）から求めて渡す

#### TimeSlotSelector

| 項目 | 内容 |
|---|---|
| 役割 | 選んだ日付の列の時刻を決める。日中に列があるかを判定する |
| 要件 | 2.3〜2.6、9.6 |

- `select(LocalDate date, TimeInterval interval, TimeRange range, DisplaySettings display) → List<ZonedDateTime>`
- 候補は 0 時から 23 時までのうち、時が `interval.hours()` の倍数のもの（3 時間ごとなら 0、3、…、21 時）。`DAYTIME` は、時刻が日中の開始以上・終了以下のものだけ（例: 5:00〜19:00 なら 5〜19 時。3 時間ごとなら 6、9、12、15、18 時）
- 時刻の昇順。Asia/Tokyo（夏時間がないので 1 日は常に 24 時間）
- `hasDaytimeSlot(TimeInterval interval, LocalTime daytimeStart, LocalTime daytimeEnd) → boolean`: その表示間隔の候補のうち、日中（開始以上・終了以下）に入るものが 1 つ以上あるか。`select` と同じ候補と同じ日中の判定（private の共通のメソッド）を使い、列の選び方の正本を 1 か所にする（要件 9.6）。`DisplaySettings` を受け取らないのは、`DisplaySettings` の不変条件と設定の検証の両方から、作る前の値で呼ぶため
  - 例: 07:00〜08:00 は 1 時間ごとで 7・8 時があり、3 時間ごとでなし。07:10〜07:50 はどちらもなし。08:30〜09:00・09:00〜09:30 はどちらも 9 時（境目を含む）
- `DisplaySettings(int maxSpots, LocalTime daytimeStart, LocalTime daytimeEnd, int maxConcurrentRequests)`: 表示の設定を素の Java で持つ（`daytimeStart` < `daytimeEnd`、`TimeInterval` のすべての値で `hasDaytimeSlot` が真、ほかは 1 以上。違えば `IllegalArgumentException`）。不変条件にも持つので、`TimeRange.DAYTIME` の `select` は空の一覧を返さない

#### WindRelationRule

| 項目 | 内容 |
|---|---|
| 役割 | 風向（風が吹いてくる方位）と海側の方位から、向かい風・追い風・横風を決める |
| 要件 | 3.2、5.3 |

- `judge(double windDirectionDeg, int seawardBearingDeg) → WindRelation`
- 2 つの方位の差（0〜180°、円周で小さいほう）を d とする。d ≤ 向かい風の角度なら `HEADWIND`（海側から陸へ吹く）、180 − d ≤ 追い風の角度なら `TAILWIND`（陸側から海へ吹く）、それ以外は `CROSSWIND`
- 角度は「向かい風・追い風・横風を判定する角度」の設定（`head-wind-within-deg`・`tail-wind-within-deg`、合計 180 以下なので重ならない）
- （風・方位）変えない。1 つの方位との関係の判定として `WindSideSelector` から方位ごとに呼ぶ

#### WindSideSelector（風・方位）

| 項目 | 内容 |
|---|---|
| 役割 | 釣り場の海側の方位ごとに風向との関係と点数を判定し、採用した方位を選ぶ。セルの関係の表示と風向の採点の正本 |
| 要件 | 3.2、5.3〜5.5、5.12〜5.14 |

```java
public final class WindSideSelector {
    public WindSideSelector(WindDirectionScoring scoring);   // WindRelationRule は中で作る

    /** 方位ごとの関係と点数から採用した方位を選ぶ。windSpeedMs が null なら全方位を 0 点として順だけで選ぶ。 */
    public WindSide select(double windDirectionDeg, @Nullable Double windSpeedMs,
                           SpotType spotType, List<Integer> seawardBearingsDeg);

    public record WindSide(AdoptedBearing adoptedBearing, WindRelation relation,
                           int points, Judgement.WindPointsReason reason) {}
}
```
- 前提: `seawardBearingsDeg` は 1 つ以上（spots の約束。空なら `IllegalArgumentException`）
- 方位ごとの点数（`WindRelationRule.judge` の関係から）:
  - 風速が下限未満 → 0、`BELOW_MIN_WIND_SPEED`（要件 5.5）
  - 追い風で風速が強い追い風の風速以上 → `round(strongTailWindPoints × 重み)`、`STRONG_TAILWIND`（要件 5.12）
  - それ以外 → 向かい風・追い風は `round(点数 × 重み)`、横風は 0、`RELATION`（要件 5.3、5.4）
  - 風速が null → 0、`RELATION`（呼び出し側の採点はデータなしにするので、点数は表示の順を決めるだけに使う）
- 採用の順（要件 5.13）: 点数の降順 → 関係が追い風・横風・向かい風の順 → 方位の値の昇順。並びの最初の 1 つを採る。方位が 1 つならそれを採る
- 丸めは `Math.round`（既存の重みの丸めと同じ）。ほかの方位の点数を足さない（要件 5.14）

#### WindDangerScale（風・方位）

| 項目 | 内容 |
|---|---|
| 役割 | 風速の危険度のしきい値と段階ごとの点数を持ち、危険度を判定する |
| 要件 | 5.2、12.1〜12.4 |

```java
public record WindDangerScale(
        Map<WindDangerLevel, LevelThreshold> thresholds,   // SAFE 以外の 4 段階。その段階に入る下限
        Map<WindDangerLevel, Integer> points)               // 5 段階すべて
{
    public record LevelThreshold(double windSpeedMsAtLeast, double gustMsAtLeast) {}

    /** 風速による段階と、最大瞬間風速（null なら判定しない）による段階の高いほうを採る。 */
    public WindDanger dangerFor(double windSpeedMs, @Nullable Double windGustMs);
    public int pointsFor(WindDangerLevel level);
}
```
- 段階の決め方: 値がその段階の下限以上である最も高い段階。どの下限にも届かなければ `SAFE`。境目ちょうどは上の段階に入る（既存の `ThresholdScale` の「ちょうどは次の段」と同じ向き）
- 不変条件（コンストラクタ、違えば `IllegalArgumentException`）: `thresholds` は `SAFE` 以外の 4 段階を、`points` は 5 段階をすべて持つ。下限は有限で正、段階の低い順に風速・最大瞬間風速のそれぞれで厳密に増える。点数は段階の低い順に増えない（要件 5.2「高い段階に高い点数を与えない」）
- 既存の `ThresholdScale` は使わない。危険度は採点の点数だけでなく段階そのものを表示に使い、最大瞬間風速の 2 つ目のしきい値を持つため（`ThresholdScale` は有義波高と降水量に残す）

#### ApparentTemperatureRule（風・方位）

| 項目 | 内容 |
|---|---|
| 役割 | 気温と風速から体感温度を求める |
| 要件 | 13.1、13.2、13.4 |

- `static @Nullable Integer celsius(@Nullable Double temperatureC, @Nullable Double windSpeedMs)`: どちらかが null なら null。それ以外は 気温 − 風速 × 1（℃ / (m/s)。要件 13.1 が決めた係数なので設定にしない）を、小数第 1 位で四捨五入した整数（0.5 は 0 から遠い側。`BigDecimal` の `RoundingMode.HALF_UP`。−2.5 ℃ は −3 ℃）
- 丸めを画面（`#numbers.formatDecimal`）に任せないのは、Thymeleaf の数値の書式の丸めの向きに依存しないため

#### TideMovementRule

| 項目 | 内容 |
|---|---|
| 役割 | 潮位の動き（上げ・下げ、満潮付近・干潮付近）を決める |
| 要件 | 3.1、4.2 |

- `movement(ZonedDateTime t, List<TideEvent> highs, List<TideEvent> lows, Duration tideEventWindow) → @Nullable TideMovement`
  - 満干は条件データの 4 日分すべて（日付の境目の前後を含む）
  - |t − 満潮| ≤ 前後の時間 なら `NEAR_HIGH`、干潮なら `NEAR_LOW`（両方に当たるときは近いほう）
  - それ以外は、t より後の最初の満干が満潮なら `RISING`、干潮なら `FALLING`。後がなければ、t より前の最後の満干が干潮なら `RISING`、満潮なら `FALLING`。満干がなければ `null`

#### NearestTime

| 項目 | 内容 |
|---|---|
| 役割 | 時刻の列から、前後の時間内で最も近い時刻を探す。潮の名前を持たない汎用の処理で、満干の前後（`TideMovementRule`、潮が動く時間帯）と日の出・日の入りの前後（まずめ）の判定に共通で使う |
| 要件 | 4.2、5.8、5.10 |

- `within(ZonedDateTime t, List<ZonedDateTime> times, Duration window) → Optional<ZonedDateTime>`: 前後の時間内で最も近い時刻。境目は含む（ちょうど前後の時間の差は内側）。同じ近さなら早いほう

#### ThresholdScale・ScoringParameters

| 項目 | 内容 |
|---|---|
| 役割 | 採点パラメータを素の Java で持ち、不変条件を守る |
| 要件 | 5.2、5.4、5.6、5.7、5.9、5.12、9.1 |

```java
public record ThresholdScale(List<Threshold> thresholds, int pointsAtOrAbove) {
    public record Threshold(double below, int points) {}  // 値 < below なら points（最初に当たった段）
    public int pointsFor(double value);                    // どの段にも当たらなければ pointsAtOrAbove
}

public record ScoringParameters(
        int baseScore,
        WindDangerScale windDanger,                      // （風・方位）windSpeedMs（ThresholdScale）を置き換える
        WindDirectionScoring windDirection,
        Map<SpotType, ThresholdScale> waveHeightM,       // すべての種別を持つ
        ThresholdScale precipitationMm,
        Duration tideEventWindow, int movingTidePoints,  // 満潮・干潮の前後の時間、潮が動く時間帯の点数
        Map<TidePhase, Integer> tidePhasePoints,         // すべての潮回りを持つ
        Duration sunEventWindow, int mazumePoints)       // 日の出・日の入りの前後の時間、まずめの点数
{
    public record WindDirectionScoring(
            int headWindWithinDeg, int tailWindWithinDeg,
            int headWindPoints, int tailWindPoints,      // 重みを掛ける前の点数（向かい風は 0 以下、追い風は 0 以上）
            double minWindSpeedMs,
            double strongTailWindMs,                     // （風・方位）強い追い風の風速。minWindSpeedMs 以上
            int strongTailWindPoints,                    // （風・方位）強い追い風の点数。重みを掛ける前の値で 0 以下
            Map<SpotType, Double> spotTypeWeights) {}
}
```
- コンストラクタは、しきい値の昇順、種別・潮回りのキーがそろっていることを確かめ、違えば `IllegalArgumentException`（設定の検証を通った後では起こらない）
- （風・方位）`WindDirectionScoring` は `strongTailWindMs >= minWindSpeedMs` と `strongTailWindPoints <= 0` も確かめる

#### ReferenceScorer

| 項目 | 内容 |
|---|---|
| 役割 | 1 釣り場・1 時刻の参考スコアと根拠を求める |
| 要件 | 5.1〜5.14、6.2〜6.4、6.7、6.8、7.1〜7.3、8.2、12.5、13.5 |

- `new ReferenceScorer(ScoringParameters)`、`score(ScoringInput) → ReferenceScore`
- `ScoringInput(HourlyValues values, SpotType spotType, List<Integer> seawardBearingsDeg, boolean farForecastPoint, List<TideEvent> highs, List<TideEvent> lows, boolean tideEventsEstimated, @Nullable ZonedDateTime sunrise, @Nullable ZonedDateTime sunset, TidePhase tidePhase)`（（風・方位）方位を並びにする。1 つ以上、変更できない形で持つ）

| 採点項目 | 判定に必要な値 | 点数 |
|---|---|---|
| 風速 | 風速（最大瞬間風速は任意） | （風・方位）`windDanger.pointsFor(windDanger.dangerFor(風速, 最大瞬間風速).level())`。判定に危険度と最大瞬間風速を入れる（要件 5.2、6.8、12.2〜12.4） |
| 風向 | 風速、風向 | （風・方位）`WindSideSelector.select` の採用した方位の点数と理由（要件 5.3〜5.5、5.12〜5.14） |
| 有義波高 | 有義波高 | `waveHeightM[種別].pointsFor(波高)`。遠方の予報地点なら判定に印を付ける（要件 5.6、8.2） |
| 降水量 | 降水量 | `precipitationMm.pointsFor(降水量)`（要件 5.7） |
| 潮が動く時間帯 | 満干（1 回以上） | 前後の時間内に満干があれば `movingTidePoints`、なければ 0（要件 5.8） |
| 潮回り | なし（常にある） | `tidePhasePoints[潮回り]`（要件 5.9） |
| まずめ | 日の出・日の入り | 前後の時間内に日の出か日の入りがあれば `mazumePoints`（両方でも 1 回）。どちらにも当たらず、どちらかが欠けていればデータなし（要件 5.10） |

- 判定に必要な値が欠けている項目は 0 点・`Judgement.NoData`（要件 7.1）。風速・有義波高・降水量がすべて欠けていれば `NotScorable`（要件 7.3）
- 丸めは `Math.round`（0.5 は正の無限大の側）。時刻・乱数・設定以外の状態を使わないので、同じ入力から常に同じ結果になる（要件 5.11）
- （風・方位）気温と体感温度は `ScoringInput` に入れず、採点項目も足さない（要件 13.5）。根拠は今までどおり 7 項目

#### ComparisonAssembler

| 項目 | 内容 |
|---|---|
| 役割 | 1 釣り場の比較対象と条件データから、選んだ日付の行を組み立てる |
| 要件 | 1.2、3.1、3.5、4.1、4.3、4.6、6.6、8.1、8.3、8.4 |

- `new ComparisonAssembler(ScoringParameters, WindRelationRule)`、`assemble(ComparedSpot, ConditionsSnapshot, LocalDate date, List<ZonedDateTime> timeSlots) → SpotRow.Compared`
- セル: 各時刻の時間別の値（ないときは全項目 `null`）、16 方位、風向の関係（風向がなければ `null`）、潮位の動き、参考スコア
- （風・方位）風向の関係と採用した方位は `WindSideSelector.select(風向, 風速, 種別, 方位の並び)` から取る（採点と同じ結果）。危険度は風速があれば `WindDangerScale.dangerFor`、体感温度は `ApparentTemperatureRule.celsius(気温, 風速)`。行に `ComparedSpot.seawardBearingsDeg` を入れる
- （風・方位）コンストラクタは `new ComparisonAssembler(ScoringParameters)` にし、`WindRelationRule` を外から受け取らない（`WindSideSelector` が中で使う）
- 最も高い時間帯: `Scored` のうち最大の `score` のセルすべてに `best = true`。`Scored` が 1 つもなければなし（要件 6.6）
- 日別の要約: 選んだ日付の `DailyValues` から。潮汐の取得状態が `MISSING` なら基準面 `null`・満干は空
- 行の警告（要件 4.3、4.6、8.1、8.3、8.4）:

| 条件（`ConditionsSnapshot`） | 警告 |
|---|---|
| 波の取得状態が `MISSING` でなく、遠方の予報地点 | `FarForecastPoint(距離)` |
| 気象・波の取得状態が `MISSING` | `MissingData(WEATHER / WAVES)` |
| 潮汐の取得状態が `MISSING` | `NoTideData` |
| 潮汐の取得状態が `FALLBACK` | `TideFallback(代替の理由)` |
| 取得状態の `stale` が true | `StaleData(種類, 取得時刻)` |

#### ComparedSpot・ConditionsSnapshot（写し）
```java
public record ComparedSpot(String name, Coordinates location, SpotType type,
                           List<Integer> seawardBearingsDeg,  // （風・方位）1〜4 つ、値の小さい順。変更できない形で持つ
                           @Nullable String tideStationCode) {}

public record ConditionsSnapshot(
        List<HourlyValues> hourly,                 // 要求の 4 日の 0〜23 時
        List<DailyValues> daily,                   // 要求の 4 日
        SourceSnapshot weather, SourceSnapshot waves, SourceSnapshot tide,
        @Nullable Double waveForecastPointDistanceKm, boolean farFromLocation,
        @Nullable TideDatum tideDatum,
        @Nullable SourceProblem tideFallbackReason,
        List<Attribution> attributions) {

    public record DailyValues(LocalDate date, List<TideEvent> highTides, List<TideEvent> lowTides,
                              boolean tideEventsEstimated, @Nullable ZonedDateTime sunrise,
                              @Nullable ZonedDateTime sunset, TidePhase tidePhase) {}

    public record SourceSnapshot(SourceState state, @Nullable ZonedDateTime fetchedAt,
                                 boolean stale, @Nullable SourceProblem problem) {}

    public enum SourceState { OK, MISSING, FALLBACK }
}
```

### comparison の application

#### CompareSpotsService

| 項目 | 内容 |
|---|---|
| 役割 | 入力 port の実装。比較対象と条件データを集め、行を組み立てる |
| 要件 | 1.1、1.3、1.4、7.4、10.1、11.2、11.3 |

- `new CompareSpotsService(SpotSource, ConditionsSource, ScoringParameters, DisplaySettings, Clock)`
- `resolveSelection`: `SelectionResolver.resolve(input, LocalDate.now(clock))`
- `compare`:
  1. `spotSource.findComparisonTargets()`（名前順）。先頭から表示上限までを表示し、残りの件数を `hiddenSpotCount` にする（要件 1.4）。表示しない釣り場の条件データは要求しない
  2. 釣り場ごとに `conditionsSource.find(location, tideStationCode, 比較できる日付の初日, 最終日)` を 1 回ずつ呼ぶ（要件 11.3）。`Executors.newVirtualThreadPerTaskExecutor()` で並行にし、呼び出しを `Semaphore(同時に要求する釣り場数の上限)` の取得と解放（try / finally）で囲む（要件 11.2）
  3. `Found` は `ComparisonAssembler.assemble`、`Unavailable` は `SpotRow.Unavailable`（要件 7.4）。行の順は比較対象の順のまま
  4. 出典は、比較できた行の出典を行の順に集め、重複を除く（`Attribution` の等価で判定、要件 10.1）
- 割り込まれた（`InterruptedException`）ときは割り込みの状態を戻して `IllegalStateException` にする（想定外の失敗）

#### 出力 port
```java
public interface SpotSource {
    /** 比較対象の釣り場を名前順で返す。0 件なら空。 */
    List<ComparedSpot> findComparisonTargets();
}

public interface ConditionsSource {
    /** 1 釣り場の条件データ。取得できなければ例外にせず Unavailable を返す。 */
    ConditionsLookup find(Coordinates location, @Nullable String tideStationCode,
                          LocalDate startDate, LocalDate endDate);

    sealed interface ConditionsLookup {
        record Found(ConditionsSnapshot snapshot) implements ConditionsLookup {}
        record Unavailable() implements ConditionsLookup {}
    }
}
```

### comparison のアダプタ

#### SpotSourceAdapter・ConditionsSourceAdapter

| アダプタ | 呼ぶもの | 写し方 |
|---|---|---|
| SpotSourceAdapter | `FindSpotsUseCase.findComparisonTargets()` | `SpotView` → `ComparedSpot`（名前、座標、種別、海側の方位の並び `seawardBearingsDeg()`、地点コード）。（風・方位）移行用の `seawardBearingDeg()` は呼ばない |
| ConditionsSourceAdapter | `MarineConditionsUseCase.get(new ConditionsQuery(location, startDate, endDate, stationCode))` | `MarineConditions` → `ConditionsSnapshot`（時間別・日別の値、取得状態、波の予報地点の距離と遠方かどうか、潮位の基準面と代替の理由、出典）。（風・方位）時間別の値に気温 `temperatureC` を写す |

- 写しの書き方: 上流（spots・conditions）と comparison に同じ単純名の型がある（`SpotType`、`TidePhase`、`TideDatum`、`TideEvent`、`SourceProblem`、`Attribution`）。出力アダプタでは comparison の型だけを import し、上流の型は完全修飾名で書く（例: `com.letsgofishing.conditions.TidePhase`）。上流のメソッドの戻り値を受ける変数には `var` を使い、型名を繰り返さない
- 列挙の写し（`SpotType`、`TidePhase`、`TideDatum`、`SourceState`、`SourceProblem`）は、`default` のない `switch` 式で網羅する。`valueOf(name())` では写さない。上流に値が増えたら、実行時ではなくコンパイルで失敗させるため
- `ConditionsSourceAdapter` の失敗の扱い（要件 7.4、error-handling.md「一部だけの失敗」）:
  - `InvalidConditionsQueryException`（釣り場の座標が対象範囲の外など）→ DEBUG を出して `Unavailable`
  - そのほかの `RuntimeException`（DB の接続断など）→ ERROR をスタックトレース付きで 1 回出して `Unavailable`。投げ直さない
  - ログには座標と期間を出す（釣り場の名前・メモは出さない）

#### ComparisonController

| 項目 | 内容 |
|---|---|
| 役割 | 比較画面の枠と、一覧の部分 HTML を返す。ビジネス判断を持たない |
| 要件 | 1.3〜1.6、2.7〜2.9、3.3〜3.7、4.1〜4.6、6.1、6.5、8.1〜8.4、10.1、11.1、11.4 |

**契約**: Service [ ] / API [x] / Event [ ] / Batch [ ] / State [ ]

##### API の契約
| メソッド | パス | 要求 | 応答 | エラー |
|---|---|---|---|---|
| GET | `/comparison` | クエリ `date`・`interval`・`range`（任意の文字列） | 200: 枠のページ（`comparison/page`） | 想定外の失敗は core の 5xx |
| GET | `/comparison/table` | 同上 | 200: 一覧の部分 HTML（`comparison/fragments/table :: table`）とヘッダー `HX-Replace-Url: /comparison?date=…&interval=…&range=…` | 想定外の失敗は core のエラーの部分 HTML（500） |

- パラメータは `@RequestParam(required = false) @Nullable String` で受け、型の変換をしない（不正な値で 400 にしない。要件 2.9）
- `HX-Replace-Url` の値は解釈した後の選択から作る（既定値に置き換えた項目も正しい値になる）
- 釣り場を変える操作（登録・編集・削除・比較対象の切り替え）を持たない（要件 1.6）

##### 画面の構成（Implementation Notes）
- **枠（`page.html`）**: 見出し、「スコアは参考値です」の表示（要件 6.1）、選択の操作（日付は比較できる日付の 4 つ、表示間隔と表示範囲はラジオボタン）、無効だった項目の告知（要件 2.9）、一覧の要素 `<div id="comparison-table" hx-get="/comparison/table?…" hx-trigger="load">` と読み込み中の表示（`.htmx-indicator`、要件 11.1）
  - 選択の操作は `<form hx-get="/comparison/table" hx-trigger="change" hx-target="#comparison-table" hx-indicator="#comparison-table">`。一覧の要素だけを差し替える（要件 2.7）
  - 一覧の読み込みが 5xx・通信の失敗で終わったときは、core の `htmx-setup.js` がエラーの部分 HTML（メッセージと再読み込みの操作）を一覧の要素に入れる（要件 11.4）
- **一覧（`table.html`）**:
  - 比較対象が 0 件: 「比較対象の釣り場がありません」と `/spots` へのリンク（要件 1.3）
  - 表示していない釣り場: 「ほかに N 件の比較対象があります（表示上限 M 件）」（要件 1.4）
  - 一覧の要求でも無効だった項目があれば告知する（日付の変わり目、要件 2.9）
  - 行の見出し: 名前、種別、日の出・日の入り、潮回り、満潮・干潮の時刻（基準面を併記。推定値なら「推定」）、行の警告（要件 1.2、3.5、4.1、4.3、4.6、8.1、8.3、8.4）。取得できなかった行は「条件データを取得できませんでした」だけを出す（要件 7.4）
  - 一覧の下に出典（表示文・リンク・ライセンス、要件 10.1）
- **セル（`cell.html`）**: 風速・風向（16 方位と向かい風・追い風・横風）・最大瞬間風速・天気・降水量・有義波高・潮位の動き、参考スコアの数値と色の区分、欠けの印、最大の加点・減点の項目名（要件 3.1〜3.4、6.2、6.5、7.2）。算出不可なら「算出不可」（要件 7.3）。最も高い時間帯は強調のクラスと「最高」の文字（色だけに頼らない、要件 6.6）
  - セル全体を `<button popovertarget="detail-{行}-{列}">` にし、`<div popover id="detail-{行}-{列}">` に詳細を置く（要件 3.6）。詳細には全条件値（うねり・波の周期と波向・潮位 cm と基準面）と、根拠の表（項目名、判定に使った値、点数、判定の説明）、基準点と範囲に収める前の合計、収めたかどうかを出す（要件 4.1、6.3、6.4、8.2）
  - 値なしは「—」、潮汐データがなければ「データなし」（要件 3.7、4.6）
  - スコアの色の区分は画面の表示だけの区分（70 以上・40 以上・それ未満）で、数値を常に併記する（要件 6.5）
  - （風・方位）セルの要約: 風の行に危険度の段階名（色の区分つき。風速がなければ「—」）、関係の後に、行の方位が 2 つ以上なら採用した方位（「追い風（西 270°）」）、体感温度の行（「体感 3 ℃」。なければ「—」）（要件 3.1、3.2、12.5、12.7、13.2、13.4）
  - （風・方位）詳細: 危険度の段階名・海面の様子・判断の目安と、最大瞬間風速で引き上げたこと（要件 12.6、6.8）。段階名・海面の様子・判断の目安の文言は、brief.md「追加の検討: 風の危険度」の表の文をそのまま `comparison.wind-danger.<段階>`・`.sea`・`.advice` に使い、実装で書き換えない（文を変えるときは brief と要件の側で決める）。気温（小数第 1 位）と体感温度、体感温度が「気温から風速 1 m/s につき 1 ℃ 下げた目安」であること（要件 13.3）。風向に採用した方位（方位が 2 つ以上のとき）
  - （風・方位）危険度の色の区分は段階ごとのクラス（`wind-danger-<段階>`）で、段階名を常に文字で出す（要件 12.7）。セルのスコアの色とは別の場所（風の行の段階名）に付ける
- **グラフ**: 作らない。潮位の数値は各釣り場の行と詳細にだけ出し、釣り場をまたいで並べたり順位を付けたりしない（要件 4.4、4.5）
- **天気の表示名**: `comparison.weather-code.<コード>`。メッセージがなければコードの数値を出す（要件 3.3、3.4）

| コード | 表示名 | コード | 表示名 | コード | 表示名 |
|---|---|---|---|---|---|
| 0 | 快晴 | 56 | 弱い着氷性の霧雨 | 75 | 大雪 |
| 1 | 晴れ | 57 | 強い着氷性の霧雨 | 77 | 霧雪 |
| 2 | 晴れ時々曇り | 61 | 小雨 | 80 | 弱いにわか雨 |
| 3 | 曇り | 63 | 雨 | 81 | にわか雨 |
| 45 | 霧 | 65 | 大雨 | 82 | 激しいにわか雨 |
| 48 | 着氷性の霧 | 66 | 弱い着氷性の雨 | 85 | 弱いにわか雪 |
| 51 | 弱い霧雨 | 67 | 強い着氷性の雨 | 86 | 強いにわか雪 |
| 53 | 霧雨 | 71 | 小雪 | 95 | 雷雨 |
| 55 | 強い霧雨 | 73 | 雪 | 96・97・99 | ひょうを伴う雷雨・激しい雷雨・強いひょうを伴う雷雨 |

### config

#### ComparisonProperties

- `@Validated @ConfigurationProperties("letsgofishing.comparison")` の `record`。入れ子は構成要素に `@Valid @NotNull`。種別・潮回りごとの値は、列挙の値ごとの構成要素を持つ `record`（`breakwater`・`rocky`・`surf`、`ooshio`…`wakashio`）にし、欠けた値がその項目名でエラーになるようにする
- 誤りがあれば起動を失敗させ、Spring Boot の起動時のエラーの報告に不正な項目名（例: `letsgofishing.comparison.scoring.wind-speed.thresholds[1].below`）を出す（要件 9.4、error-handling.md「設定の誤りは起動時に止める」）
- 日中に列がない設定（要件 9.6）は、`Display` の関係の検査 `@AssertTrue(message = "daytime-start and daytime-end must include a time slot for every interval") isDaytimeSlotForEveryInterval()` で止める。`TimeInterval.values()` のすべてで `TimeSlotSelector.hasDaytimeSlot` が真であること。項目名は報告に `letsgofishing.comparison.display.daytimeSlotForEveryInterval` と出て、理由の文に `daytime-start`・`daytime-end` が出る（既存の `isDaytimeStartBeforeEnd` と同じ形）
  - どちらかが未設定、または開始が終了より前でなければ真を返し、その項目の検証と `isDaytimeStartBeforeEnd` に任せる（1 つの誤りに 2 つのエラーを出さない）
  - 表示間隔の全値を回すので、表示間隔を足しても検証の漏れが起きない
- `toScoringParameters()`・`toDisplaySettings()` で素の Java の値にしてユースケースに渡す

| キー（`letsgofishing.comparison.`） | 既定値 | 検証 | 要件 |
|---|---|---|---|
| `display.max-spots` | `10` | 1 以上 50 以下 | 1.4、9.2 |
| `display.daytime-start` / `daytime-end` | `05:00` / `19:00` | 開始 < 終了。どの表示間隔でも日中に列が 1 つ以上ある | 2.6、9.2、9.6 |
| `display.max-concurrent-requests` | `3` | 1 以上 10 以下 | 11.2、9.2 |
| `scoring.base-score` | `50` | 0 以上 100 以下 | 5.1 |
| `scoring.wind-danger.{fishing-limit,caution,warning,extreme}.wind-speed-ms` | `4` / `6` / `8` / `10`（その段階に入る風速の下限） | 有限で正、段階の低い順に厳密に増える | 5.2、12.2 |
| `scoring.wind-danger.{fishing-limit,caution,warning,extreme}.gust-ms` | `6` / `8` / `10` / `15`（その段階に入る最大瞬間風速の下限） | 有限で正、段階の低い順に厳密に増える | 12.3 |
| `scoring.wind-danger.points.{safe,fishing-limit,caution,warning,extreme}` | `15` / `5` / `-5` / `-20` / `-35` | 段階の低い順に増えない | 5.2 |
| `scoring.wind-direction.strong-tail-wind-ms` | `8` | 有限で `min-wind-speed-ms` 以上 | 5.12 |
| `scoring.wind-direction.strong-tail-wind-points` | `-10` | 0 以下 | 5.12 |
| `scoring.wind-direction.head-wind-within-deg` / `tail-wind-within-deg` | `45` / `45` | 0〜180、合計 180 以下 | 5.3 |
| `scoring.wind-direction.head-wind-points` / `tail-wind-points` | `-10` / `5` | 向かい風は 0 以下、追い風は 0 以上 | 5.3 |
| `scoring.wind-direction.min-wind-speed-ms` | `3` | 0 以上 | 5.5 |
| `scoring.wind-direction.spot-type-weights.{breakwater,rocky,surf}` | `1.0` / `1.5` / `1.5` | 0 以上 | 5.4 |
| `scoring.wave-height.breakwater` | 0.5 未満 +10、1.0 未満 +5、1.5 未満 −5、2.5 未満 −20、以上 −40 | しきい値が正で昇順 | 5.6 |
| `scoring.wave-height.rocky` | 0.5 未満 +10、1.0 未満 0、1.5 未満 −15、2.0 未満 −30、以上 −50 | 同上 | 5.6 |
| `scoring.wave-height.surf` | 0.5 未満 0、1.0 未満 +5、1.5 未満 0、2.0 未満 −15、以上 −35 | 同上 | 5.6 |
| `scoring.precipitation` | 0.1 未満 0、1 未満 −5、3 未満 −15、以上 −30 | しきい値が正で昇順、点数が非増加 | 5.7 |
| `scoring.moving-tide.window` / `points` | `1h` / `10` | 0 より長く 6 時間以下 / 0 以上 | 5.8 |
| `scoring.tide-phase-points.{ooshio,nakashio,koshio,nagashio,wakashio}` | `10` / `5` / `-5` / `-10` / `-5` | 整数 | 5.9 |
| `scoring.mazume.window` / `points` | `1h` / `10` | 0 より長く 6 時間以下 / 0 以上 | 5.10 |

- しきい値の段の YAML: `thresholds: [{below: 3, points: 15}, …]` と `points-at-or-above: -35`
- （風・方位）既定値の根拠: 風速の下限と点数は brief の 5 段階の表（0〜3・4〜5・6〜7・8〜9・10 以上 m/s）と、改訂前の `wind-speed` の 5 段の点数をそのまま段階に当てたもの。最大瞬間風速の下限は、予報の最大瞬間風速が平均の 1.5〜2 倍近くになることと、brief の例（風速 6 m/s・最大瞬間風速 10 m/s を「要警戒・撤収検討」にする）から決めた。強い追い風の風速は、落水の危険が高まる「要警戒・撤収検討」の下限にそろえ、点数は向かい風と同じ大きさにした。値の比較は `research.md`
- （風・方位）`wind-danger` は段階ごとの `record`（`fishing-limit`・`caution`・`warning`・`extreme` と `points` の 5 つ）にし、欠けた値がその項目名でエラーになるようにする（既存の種別・潮回りと同じ形）。下限の昇順と点数の非増加は `WindDanger` の関係の検査（`@AssertTrue`）で、項目名に `wind-speed-ms`・`gust-ms`・`points` を出す
- （風・方位）改訂前の `scoring.wind-speed` は消す。運用者の `config/comparison.yml` や本番のタスク定義の環境変数（`LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_*`）に残っていても Spring Boot は未知のキーとして無視し、起動は止まらない（`@ConfigurationProperties` の既定の `ignoreUnknownFields`）。新しいキーは同梱の既定値で動くので、運用者は必要なときだけ `wind-danger` を書く。設定ファイルと環境変数の書き換え方を `docs/operations/comparison-settings.md` に書き、本番の確認は下の「デプロイの順（風・方位）」で行う
- 既定値は jar の中の `application.yml` に置く（要件 9.3）。`spring.config.import: optional:file:./config/comparison.yml` で運用者のファイルを取り込み、あればこちらが優先される。ファイルの変更は再起動で反映される（要件 9.5）。リストは丸ごと置き換わることを `docs/operations/comparison-settings.md` に書く
- `ComparisonConfig` は `CompareSpotsUseCase` の Bean と、ナビゲーションの `NavigationItem("比較", "/comparison", 20)`（要件 1.5）を登録する

## データモデル

### ドメインモデル
- comparison は保存するデータを持たない。比較一覧は要求ごとに、上流の結果から組み立てて捨てる
- 不変条件: 参考スコアは 0〜100、`unclampedTotal = baseScore + Σ points`、`clamped ⇔ unclampedTotal ∉ [0, 100]`。`bases` は常に 7 項目で `ScoringItem` の順。`Cell` の並びは `timeSlots` と同じ
- 上流との対応（写し）は「comparison のアダプタ」の表のとおり。値なしは `null` のまま写し、0 にしない

### 用語集の差分（`docs/glossary/comparison.yaml`）
- `module: com.letsgofishing.comparison`、`scope.packages: [com.letsgofishing.comparison]`、`scope.configPrefixes: [letsgofishing.comparison]`
- 英語名とコード上の場所は次のとおり。YAML には、そのコードを作るタスクで書く（用語集の検査はコード上の場所の実在を確かめるため。research.md の判断）

| 用語 | en | 主なコード上の場所 |
|---|---|---|
| 比較画面 | `comparison` | `java:…comparison.adapter.in.web.ComparisonController` |
| 表示上限 | `maxSpots` | `config:letsgofishing.comparison.display.max-spots` |
| 比較できる日付 | `ComparableDates` | `java:…comparison.domain.ComparableDates`、`java:…comparison.Selection#comparableDates` |
| 時間帯 | `timeSlots` | `java:…comparison.ComparisonTable#timeSlots` |
| 表示間隔 / 表示範囲 | `TimeInterval` / `TimeRange` | 同名の列挙 |
| 終日 / 日中 | `ALL_DAY` / `DAYTIME` | `TimeRange` の値、`config:…display.daytime-start`・`daytime-end` |
| セル | `Cell` | `java:…comparison.Cell` |
| 潮位の動き | `TideMovement` | `java:…comparison.TideMovement` |
| 向かい風 / 追い風 / 横風 | `HEADWIND` / `TAILWIND` / `CROSSWIND` | `WindRelation` の値 |
| 向かい風・追い風・横風を判定する角度 | `windRelationAngles`（`headWindWithinDeg`・`tailWindWithinDeg`） | `config:…scoring.wind-direction.head-wind-within-deg` ほか |
| 参考スコア | `ReferenceScore` | `java:…comparison.ReferenceScore` |
| 基準点 | `baseScore` | `config:…scoring.base-score` |
| 採点項目 | `ScoringItem` | `java:…comparison.ScoringItem` |
| 加点・減点 | `points` | `java:…comparison.ScoreBasis#points` |
| しきい値 | `ThresholdScale` | `java:…comparison.domain.ThresholdScale` |
| 種別ごとの重み | `spotTypeWeights` | `config:…scoring.wind-direction.spot-type-weights` |
| 風向の採点を行う風速の下限 | `minWindSpeedMs` | `config:…scoring.wind-direction.min-wind-speed-ms` |
| 潮が動く時間帯 | `movingTide` | `java:…comparison.ScoringItem#MOVING_TIDE` |
| 満潮・干潮の前後の時間 | `tideEventWindow` | `java:…comparison.domain.ScoringParameters#tideEventWindow` |
| 日の出・日の入りの前後の時間 | `sunEventWindow` | `java:…comparison.domain.ScoringParameters#sunEventWindow` |
| 潮回りごとの点数 | `tidePhasePoints` | `config:…scoring.tide-phase-points` |
| 根拠 | `ScoreBasis` | `java:…comparison.ScoreBasis` |
| 範囲に収める | `clamped` | `java:…comparison.ReferenceScore.Scored#clamped` |
| 採点パラメータ | `ScoringParameters` | `java:…comparison.domain.ScoringParameters` |
| 同時に要求する釣り場数の上限 | `maxConcurrentRequests` | `config:…display.max-concurrent-requests` |
| データなし / 欠けの印 / 算出不可 | `NoData` / `partial` / `NotScorable` | `Judgement.NoData`、`ReferenceScore.Scored#partial`、`ReferenceScore.NotScorable` |
| 欠けているデータの種類（新しい用語） | `DataKind` | `java:…comparison.DataKind` |
| 行の警告（新しい用語） | `RowNotice` | `java:…comparison.RowNotice` |
| 16 方位（新しい用語） | `CompassPoint` | `java:…comparison.CompassPoint` |
| 風速の危険度（風・方位、新しい用語） | `WindDanger`（段階は `WindDangerLevel`） | `java:…comparison.WindDanger`、`java:…comparison.WindDangerLevel`、`config:…scoring.wind-danger` |
| 最大瞬間風速による引き上げ（風・方位、新しい用語） | `raisedByGust` | `java:…comparison.WindDanger#raisedByGust` |
| 強い追い風（風・方位、新しい用語） | `strongTailWind` | `config:…scoring.wind-direction.strong-tail-wind-ms`、`java:…comparison.Judgement.WindPointsReason#STRONG_TAILWIND` |
| 採用した方位（風・方位、新しい用語） | `AdoptedBearing` | `java:…comparison.AdoptedBearing`、`java:…comparison.domain.WindSideSelector` |
| 体感温度（風・方位、新しい用語） | `apparentTemperatureC` | `java:…comparison.CellConditions#apparentTemperatureC`、`java:…comparison.domain.ApparentTemperatureRule` |

- 英語名を持たない用語（運用者、天気の表示名、詳細、値の欠け、朝まずめ・夕まずめ、設定ファイル、既定の設定、読み込み中、再読み込み）は `en: null` のまま
- 上流の写し（`SpotType`、`TidePhase` など）は上流の用語と同じ概念なので、comparison の用語集には載せない（naming.md「comparison は spots・conditions と重なる語を持たない」）
- （風・方位）気温（conditions）と海側の方位の並び（spots）も上流の用語なので載せない。段階名（安全・快適など 5 つ）は「風速の危険度」の定義に書き、別の用語にしない
## エラー処理

### 方針
| 失敗 | 扱い | 画面 | ログ |
|---|---|---|---|
| URL の選択の誤り | 既定値に置き換える（例外にしない） | 告知を出して表示する（要件 2.9） | 出さない |
| 1 釣り場の条件データの業務例外（`InvalidConditionsQueryException`） | `Unavailable` | その行に「取得できませんでした」（要件 7.4） | DEBUG |
| 1 釣り場の条件データの想定外の例外 | `Unavailable`（投げ直さない） | 同上 | ERROR（1 回、スタックトレース付き） |
| ソースの欠け・代替・古いデータ | 条件データの取得状態のまま | 行の警告（要件 4.3、4.6、8.3、8.4） | 出さない（conditions が出す） |
| 比較対象の読み取りの失敗（spots の DB） | 例外のまま上げる | core のエラーの部分 HTML を一覧の位置に（要件 11.4） | ERROR（core の共通のハンドラ） |
| 通信の失敗（応答なし） | – | core の `htmx-setup.js` が一覧の位置にメッセージと再読み込み（要件 11.4） | – |
| 設定の誤り（日中に列がない設定を含む） | 起動を失敗させる | – | ERROR（不正な項目名、要件 9.4、9.6） |

- 比較画面は業務例外を投げないので、comparison の `@ControllerAdvice` は作らない

### 監視
- 新しいログのソース名・キーは作らない。`ConditionsSourceAdapter` の ERROR は、本来起こらない失敗（conditions の想定外の例外）なのでアラームの対象にしてよい

## テスト戦略

### 単体テスト（Spring を起動しない）
- `SelectionResolver`・`ComparableDates`: 4 日の範囲（2.1）、指定がなければ翌日・1 時間ごと・日中（2.2）、昨日・4 日後・読めない日付・未知の `interval`・`range` をそれぞれ既定値にして `invalidFields` に入れる（2.9）、指定がないだけなら `invalidFields` は空
- `TimeSlotSelector`: 1 時間ごと × 終日で 24 列、3 時間ごと × 終日で 0〜21 時の 8 列、日中の境目（開始・終了の時刻を含む）、3 時間ごと × 日中（2.3〜2.6）。`hasDaytimeSlot` は 07:00〜08:00 × 3 時間ごと・07:10〜07:50 × 1 時間ごとで偽、境目（08:30〜09:00、09:00〜09:30）× 両方の表示間隔で真、どの組み合わせでも `select(…, DAYTIME, …)` が空でないことと一致する（9.6）
- `DisplaySettings`: 既存の不変条件に加え、07:00〜08:00 で `IllegalArgumentException`（3 時間ごとで列がない、9.6）
- `WindRelationRule`・`CompassPoint`: 海側 180° に対し風向 180° は向かい風・0° は追い風・90° は横風、角度の境目ちょうど、0°/360° をまたぐ差（350° と 10°）、16 方位の境目（3.1、3.2、5.3）
- `TideMovementRule`: 満潮・干潮の前後の時間の内外、上げ・下げ、日付の境目（0 時台・23 時台を前後の日の満干で決める）、最後の満干より後、満干なしで `null`（3.1、4.2）
- `NearestTime`: 前後の時間内で最も近い時刻、境目ちょうどは内側でそれを超えれば空、時刻なしで空（5.8、5.10）
- `ReferenceScorer`: 項目ごとに 5.2〜5.10 の点数、種別ごとの重みと丸め、風速の下限未満は 0 点、欠けた項目はデータなし・欠けの印（7.1、7.2）、3 つとも欠けたら算出不可（7.3）、合計が 100 超・0 未満で範囲に収めて `clamped`（6.4）、遠方の予報地点の印（8.2）、最大の加点・減点（同点は項目の順、6.2）、同じ入力を 2 回で同じ結果（5.11）
- `ComparisonAssembler`: 最も高い時間帯（同点はすべて、算出不可は除く、6.6）、行の警告の 5 種類と順（4.3、4.6、8.1、8.3、8.4）、日別の要約と基準面（3.5、4.1）、時間別の値がない時刻は全項目 `null`（3.7）
- （風・方位）`ReferenceScorer`: 風速の項目が危険度の段階の点数で、判定に危険度と最大瞬間風速が入る（5.2、6.8）、風向の項目の判定に採用した方位と理由が入る（5.12〜5.14、6.7）、風速が欠ければ風速・風向ともデータなし（12.5）、気温を変えてもスコアと根拠が変わらない（13.5）
- （風・方位）`ComparisonAssembler`: セルの関係と採用した方位が、根拠の風向の判定と同じ（3.2、5.13）、風速が欠けて風向があるときも関係と採用した方位が出る、危険度と体感温度がセルに入り、欠けた値では null（12.5、13.4）、行に方位の並び
- （風・方位）`WindDangerScale`: 各段階の下限ちょうどで上の段階に入る・直前で下の段階（12.2）、平均 6 m/s・最大瞬間 10 m/s で「要警戒・撤収検討」に引き上げて `raisedByGust`（12.3）、最大瞬間風速が風速による段階以下なら引き上げない、最大瞬間風速が null なら風速だけで `byGust` が null（12.4）、段階ごとの点数（5.2）、不変条件（段階の欠け・下限の昇順・点数の非増加）の違反で `IllegalArgumentException`
- （風・方位）`WindSideSelector`: 方位が 1 つなら今までの判定と同じ点数（5.3、5.4）、90°・270° の桟橋で西風（270°）は 90° 側の追い風を採る（5.13）、強い追い風の風速以上の追い風は減点で、横風の方位があればそちらを採る（5.12、5.13）、同点（下限未満で全方位 0 点）は追い風・横風・向かい風の順、関係も同じなら値の小さい方位（5.13）、風速が null でも順で方位を決める、採用した方位以外の点数を足さない（5.14）、空の並びで `IllegalArgumentException`
- （風・方位）`ApparentTemperatureRule`: 気温 10.0・風速 3.4 で 7、四捨五入の境目（6.5 → 7、−2.5 → −3）、気温か風速が null で null（13.1、13.2、13.4）
- `CompareSpotsService`（出力 port のフェイク）: 名前順を保つ（1.1）、0 件（1.3）、表示上限と残りの件数・表示しない釣り場は要求しない（1.4）、1 釣り場が `Unavailable` でも他は比較できる（7.4）、釣り場ごとに 1 回だけ・期間は比較できる日付の 4 日（11.3）、同時の呼び出しが上限を超えない（フェイクの中で同時数を数える、11.2）、出典の重複を除く（10.1）

### 結合テスト
- `ConditionsSourceAdapterTest`: `MarineConditions` の全項目の写し、上流の各列挙の全値（`@EnumSource`）が同じ名前の comparison の値に写る、`InvalidConditionsQueryException` と `RuntimeException` が `Unavailable` になる（7.4）
- `SpotSourceAdapterTest`: `SpotView` の写しと順、`SpotType` の全値が同じ名前の値に写る
- `ComparisonControllerTest`（`@WebMvcTest`、ユースケースはモック）: 枠に選択の操作・後からの読み込みの要素・参考値の表示（2.1、6.1、11.1）、不正な値でも 200 で告知（2.9）、一覧に `HX-Replace-Url`（2.7）、名前と種別（1.2）、0 件の案内と `/spots` へのリンク（1.3）、残りの件数（1.4）、「—」・「データなし」・「算出不可」・欠けの印（3.7、4.6、7.2、7.3）、天気の表示名と数値への後退（3.3、3.4）、基準面・代替の理由・推定（4.1、4.3）、警告の文と距離・取得時刻（8.1、8.3、8.4）、詳細の Popover と根拠の表（3.6、6.3、6.4）、出典（10.1）、編集の操作がない（1.6）
- `ComparisonMessagesTest`: 列挙の全値（`SpotType` 以外の写しも含む）と、天気コードの一覧（0〜99 の 29 個）に文言がある。（風・方位）`WindDangerLevel` の全値に段階名・海面の様子・判断の目安、`WindPointsReason` の全値に判定の説明がある
- （風・方位）`ComparisonControllerTest`: 危険度の段階名と色のクラス（12.7）、詳細の海面の様子と判断の目安（12.6）、引き上げの説明（6.8）、体感温度の整数と「—」、詳細の気温と目安の注記（13.2〜13.4）、方位が 2 つ以上の行だけ採用した方位を併記し 1 つの行では出さない（3.2、6.7）、強い追い風の説明（5.12）
- （風・方位）`SpotSourceAdapterTest`: 方位の並び（90°・270°）をそのまま写す。`ConditionsSourceAdapterTest`: 気温を写し、null は null のまま
- （風・方位）`ComparisonPropertiesTest`: 同梱の既定値で `wind-danger` と強い追い風が読める（9.3）、段階の欠け・下限の昇順の誤り（風速・最大瞬間風速それぞれ）・点数の増加・強い追い風の風速が下限未満・強い追い風の点数が正で起動に失敗し、項目名が出る（9.4）、改訂前の `wind-speed` だけを書いた運用者の設定でも起動する
- `ComparisonPropertiesTest`（`ApplicationContextRunner` と `ConfigDataApplicationContextInitializer`）: 同梱の既定値で起動できる（9.3）、必須の欠落・型の誤り・範囲外・しきい値の順序の誤り・種別の欠けで起動に失敗し、項目名がエラーに出る（9.4）、`config/comparison.yml` があれば優先される（9.5）、日中に列がない設定（07:00〜08:00、07:10〜07:50、22:00〜23:59）で起動に失敗し、`display.daytimeSlotForEveryInterval` と `daytime-start`・`daytime-end` がエラーに出る・境目の設定（08:30〜09:00、09:00〜09:30）で起動できる・開始が終了より前でない設定では既存の `daytimeStartBeforeEnd` だけが出る（9.6）
- `ModularityTest`: comparison の許可する依存が `core`・`spots::query`・`conditions::query` だけ。`HexagonalArchitectureTest`（他モジュールの型は `adapter.out.<モジュール名>` だけ）はそのまま通る
- `ComparisonApplicationIntegrationTest`（全体の起動、Testcontainers、外部 API の接続先をテスト内のループバックの HTTP サーバーに向ける）: 釣り場を 2 件登録し、`/comparison/table` が 2 行を返す。2 回目の表示（日付を変えて）で外部への要求が増えない（11.3）

### E2E テスト（`./gradlew e2eTest`）
- 条件データは、テスト用の `MarineConditionsUseCase` の Bean（固定の条件データを返す）に差し替える（外部へ出ない。conditions は自分のテストで確かめている）
- 比較画面を開くと、読み込み中の後に一覧が出る（11.1）。比較対象の 2 つの釣り場が名前順に並ぶ（1.1）
- 表示間隔・表示範囲・日付を切り替えると、ページを読み直さずに一覧だけが変わり（ページに置いた印が残る）、URL のクエリが変わる。その URL を開き直すと同じ選択で出る（2.4、2.5、2.7、2.8）
- セルを押すと詳細が開き、根拠の表と合計が出る（3.6、6.3）
- （風・方位）海側の方位を 2 つ持つ釣り場（方位の並びの `SpotDraft` で登録する）のセルに採用した方位が出て、1 つの釣り場には出ない。セルに危険度の段階名と体感温度が出る（3.2、12.7、13.2）。テスト用の条件データに気温を足す

## セキュリティ
- URL の選択は文字列として受け、決まった値と ISO の日付だけを受け入れる。画面には解釈した後の値だけを出す
- 釣り場の名前などの利用者が書いた値は Thymeleaf のエスケープ（`th:text`）だけで出す。`th:utext` は使わない
- 新しい外部への接続はない（条件データは conditions が取得する）。秘密情報は使わない

## 性能
- 一覧の 1 回の表示: 上流の呼び出しは spots 1 回と、表示する釣り場ごとに conditions 1 回（要件 11.3）。保存結果があれば、conditions は DB の読み出しだけで返す
- 同時に要求する釣り場数の上限の既定は 3。conditions の 1 件あたりの DB 接続（最大 3）と合わせて最大 9 で、HikariCP の既定のプール（10）に収まる
- 保存結果がない場合の待ち時間の上限: ⌈表示する釣り場数 ÷ 上限⌉ × 約 10 秒（年をまたぐ潮位表の取得は約 20 秒）。既定（10 釣り場、上限 3）で約 40 秒。枠と読み込み中を先に出す（要件 11.1）
- 応答の大きさ: セルの詳細を含めるので、10 釣り場 × 24 列で数百 KB。表示上限と表示間隔で抑える
- 見直しの条件: 初回の表示の待ち時間が問題になる、ALB のアイドルの時間切れ（60 秒）に当たる（事前取得のバッチ化を検討する）

## 人向けの文書（docs）
- `docs/operations/comparison-settings.md` を新しく作る: 設定ファイルの場所（`./config/comparison.yml`）、キーと既定値と検証の一覧、しきい値の段の書き方（リストは丸ごと置き換わる）、起動時のエラーの読み方、再起動で反映すること
- 改訂（#30）: キーの表の `display.daytime-end` の検証に「どの表示間隔でも日中に列が 1 つ以上ある」を足し、項目どうしの関係の検査の表に `display.daytimeSlotForEveryInterval` の行（理由の文と直し方: 日中に 3 時間の倍数の時を 1 つ以上含める）を足す
- 改訂（風・方位）: `wind-speed` の節を `wind-danger` に置き換える（段階ごとの風速・最大瞬間風速の下限と点数、既定値の根拠）。`wind-direction` に `strong-tail-wind-ms`・`strong-tail-wind-points` を足す。関係の検査の表に `wind-danger` の昇順・非増加と強い追い風の検査を足す。「更新するときの注意」として、`wind-speed` は無視されるので `wind-danger` に書き換えることを書く

## デプロイの順（風・方位）
- spot-registry の方位の改訂と、この改訂を同じリリースで本番に出す（spot-registry design「移行の段階」。spots だけを先に出すと、複数の方位を持つ釣り場が最も小さい方位だけで採点される）
- DB の変更はない。設定は同梱の既定値で動くので、運用者の設定ファイルを先に直す必要はない
- 本番の比較画面の設定はタスク定義の環境変数で上書きする（deployment.md、ADR-0025）。リリースの前に、タスク定義の `LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_*` を確かめ、あれば `LETSGOFISHING_COMPARISON_SCORING_WINDDANGER_*` に書き換えるか消す。古い変数は起動を止めずに黙って無視されるため、残すと調整した値が効かないことに気づけない
- このリリースが本番で動き、旧バージョンのタスクが残っていなければ、spots の後片付け（#64）に着手できる

## 改訂履歴
- 2026-12-24（#30）: 要件 9.6 を反映した。`TimeSlotSelector.hasDaytimeSlot` を列の選び方の正本とし、`ComparisonProperties.Display` の関係の検査と `DisplaySettings` の不変条件から使う。新しいファイル・依存・設定キーはない
- 2026-12-27（Existing Spec Updates）: 要件 3.1、3.2、3.6、5.2、5.3、5.12〜5.14、6.7、6.8、9.1、12、13 を反映した。風速の危険度（`WindDangerScale`、`WindDanger`）、採用した方位（`WindSideSelector`、`AdoptedBearing`）、体感温度（`ApparentTemperatureRule`）を足し、風速の採点を危険度の段階ごとの点数に置き換えた。設定は `scoring.wind-speed` を `scoring.wind-danger` に置き換え、強い追い風の 2 つのキーを足した。spots の移行用の API を呼ばなくなる。新しい依存・DB の変更・URL の変更はない
