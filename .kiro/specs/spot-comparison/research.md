# 調査メモ: spot-comparison

## ギャップ分析（2026-12-20）

### 要約
- **新しいモジュールを 1 つ作る**: `comparison` パッケージはまだない。上流の `spots`（`FindSpotsUseCase.findComparisonTargets()`）と `conditions`（`MarineConditionsUseCase.get()`）の公開 API は、要件が前提とするデータをほぼすべて提供している。上流のコードを変えずに作れる見込みが高い
- **作るものの中心は純粋なドメイン**: 採点エンジン、風向と海側の方位の関係の判定、16 方位、潮位の動きの判定、天気コードの表示名、時間帯の選び方。どれも既存のコードにはない
- **画面は新しい htmx の型を 2 つ使う**: 枠だけを先に返して一覧を後から読み込むこと（要件 11.1）と、選択を URL に反映すること（要件 2.7）。どちらもまだこのプロジェクトで使っていない
- **要件・用語集との食い違いが 2 つある**: 「予報地点」（要件 8.1・8.2）と conditions の用語「波の格子点」、要件 8.4 の「古いデータ」の条件と `SourceStatus.stale` の意味。design の前か design の中でそろえる
- **見積もり**: 工数 L（1〜2 週間）、リスク 中

---

### 1. 現状の調査

#### 再利用できる資産

| 資産 | 場所 | 使い道 |
|---|---|---|
| `FindSpotsUseCase.findComparisonTargets()` | `spots`（`spots::query`） | 比較対象の釣り場を名前順で返す（要件 1.1）。`SpotView` は名前・座標・種別・海側の方位（`seawardBearingDeg`）・`tideStationCode` を持つ |
| `MarineConditionsUseCase.get(ConditionsQuery)` | `conditions`（`conditions::query`） | 時間別（`HourlyConditions`）・日別（`DailyConditions`）の条件、取得状態（`SourceStatuses`）、波の格子点（`WaveGrid`）、潮汐の情報（`TideInfo`）、出典（`attributions`）を 1 回で返す |
| `MarineConditionsUseCase.attributions()` | 同上 | 本機能が使い得るすべての出典 |
| `SpotType`・`TidePhase` の `label()` | 公開 API の列挙 | 種別（堤防・磯・サーフ）と潮回りの日本語の表記 |
| `NavigationItem` の Bean | `core.web` | ナビゲーションに比較画面を足す（要件 1.5）。spots と同じ型 |
| 共通レイアウト・出典のフッター | `templates/layout.html` | 必須の出典 3 つは固定の文言で常に出る（要件 10.2 は何もしなくても満たす） |
| エラーの部分 HTML と htmx の共通設定 | `fragments/error-panel.html`、`static/js/core/htmx-setup.js` | 5xx と通信の失敗を一覧の位置に出し、再読み込みの操作を付ける（要件 11.4） |
| `Clock` の Bean、`AppTime.ZONE` | `core` | 今日（Asia/Tokyo）と比較できる日付（要件 2.1・2.2） |
| `@ConfigurationProperties` + `@Validated` + `@AssertTrue` | `ConditionsProperties` | 採点設定の検証を起動時に行う型（要件 9.4）。`toSettings()` で素の Java の `record` に変えてユースケースに渡す型も同じ |
| アーキテクチャの検査 | `ModularityTest`、`HexagonalArchitectureTest` | 新しいモジュールもそのまま検査の対象になる。spots への依存は `spots::query` だけを宣言する必要がある（`ModularityTest` が宣言そのものを検査する） |
| 用語集の検査 | `src/test/java/com/letsgofishing/glossary` | `comparison.yaml` に `en`・`code`・`scope` を足すと、コードとの整合を確かめる |

#### 守る規約
- パッケージの構成: `comparison/`（公開 API）、`domain/`、`application/`、`adapter/in/web/`、`adapter/out/spots/`、`adapter/out/conditions/`、`config/`
- `package-info.java` は `@ApplicationModule(allowedDependencies = {"core", "spots::query", "conditions::query"})`
- 他モジュールの型は `adapter/out/<モジュール名>` の中だけで使い、`config` からも参照しない。ユースケースは自分の出力 port（例: `SpotSource`、`ConditionsSource`）を通す
- `domain`・`application` は素の Java。ユースケースの実装は `config` で `@Bean` にする
- 文言は `i18n/comparison.properties` に置き、`spring.messages.basename` に足す
- テンプレートは `templates/comparison/`、部分 HTML は `templates/comparison/fragments/`

---

### 2. 要件と資産の対応

凡例: ✅ 既存で足りる / 🆕 新規に作る（Missing） / ❓ 調べる（Unknown） / ⚠️ 制約（Constraint）

| 要件 | 必要なもの | 状態 | メモ |
|---|---|---|---|
| 1.1〜1.2 | 比較対象の一覧、名前・種別 | ✅ | `findComparisonTargets()` が名前順で返す |
| 1.3 | 0 件のメッセージと `/spots` へのリンク | 🆕 | 画面だけ |
| 1.4 | 表示上限と残りの件数 | 🆕 | 設定と画面 |
| 1.5 | ナビゲーションのリンク | ✅ | `NavigationItem` の Bean を `config` で登録する |
| 1.6 | 比較画面から釣り場を変えない | ✅ | `FindSpotsUseCase` だけを使えば構造で守れる |
| 2.1〜2.2 | 比較できる日付（今日〜3 日後）、既定は翌日 | 🆕 | `Clock` から求める。conditions の期間の検証（`ConditionsQueryRule`）と同じ窓 |
| 2.3〜2.6 | 表示間隔・表示範囲で列を選ぶ | 🆕 | 純粋な関数にできる |
| 2.7〜2.8 | 一覧だけの更新と URL への反映 | 🆕❓ | htmx の `hx-push-url` / `hx-replace-url` は未使用の型。戻る操作で一覧が正しく戻るかを確かめる |
| 2.9 | 不正な値を既定値に置き換えて表示 | 🆕⚠️ | `GlobalExceptionHandler` は `TypeMismatchException` を 400 にする。コントローラーは値を文字列で受け、自分で解釈する必要がある |
| 3.1 | 風速・風向・突風・天気・降水・波高・潮位の動き | ✅🆕 | 値は `HourlyConditions` にある。16 方位への変換と潮位の動きは新規 |
| 3.2 | 向かい風・追い風・横風の表示 | 🆕 | 採点と同じ判定を使う |
| 3.3〜3.4 | 天気コードの日本語の表示名 | 🆕 | conditions は WMO 天気コードの数値だけを返す。対応表を comparison に置く |
| 3.5 | 日の出入り・潮回り・満干の時刻 | ✅ | `DailyConditions` にある |
| 3.6 | セルの詳細（画面遷移なし） | 🆕❓ | 詳細を一覧に埋めておくか、htmx で取りに行くかを決める。取りに行くと要件 11.3（1 回の表示につき 1 回の要求）との関係を考える必要がある |
| 3.7 | 欠けた値は「—」 | ✅🆕 | 値は `null` で来る（0 や番兵値にならない）。表示側の整形だけ |
| 4.1〜4.3 | 基準面の併記、代替値とその理由、満干が推定値 | ✅ | `TideInfo.datum`・`source`・`fallbackReason`、`DailyConditions.tideEventsEstimated` |
| 4.4〜4.5 | 潮位をグラフにしない・釣り場間で比べない | ✅ | グラフを作らなければ満たす。作るなら釣り場ごとに分ける |
| 4.6 | 潮汐データなし | ✅ | `TideSource.NONE` と `SourceStatuses.tide` |
| 5.1〜5.11 | 採点エンジン | 🆕 | 純粋な関数。既存の資産なし |
| 5.8 / 3.1 | 潮が動く時間帯、潮位の動き（上げ・下げ・満潮付近・干潮付近） | 🆕❓ | conditions は潮位の動きを返さない。満干の時刻か時間別の潮位から求める。日付の境目（0 時台・23 時台）では前後の日の満干が要る |
| 6.1〜6.6 | 根拠、最大の加点・減点、範囲に収めたことの表示、色と数値、最高の時間帯の強調 | 🆕 | 採点の結果を内訳つきの値で返せば画面は整形だけ |
| 7.1〜7.3 | データなし・欠けの印・算出不可 | 🆕 | 採点エンジンの中で扱う |
| 7.4 | 釣り場ごとの取得の失敗 | 🆕⚠️ | `get()` は外部の障害では例外を投げないが、`InvalidConditionsQueryException`（座標が対象範囲の外など）と想定外の例外は投げる。釣り場ごとに捕まえて行の表示にする必要がある |
| 8.1〜8.2 | 波の格子点が遠いことと距離 | ✅ | `WaveGrid.farFromLocation`・`distanceKm` |
| 8.3 | 欠けているデータの種類 | ✅ | `SourceStatuses` の `state == MISSING` |
| 8.4 | 古いデータと取得時刻 | ✅⚠️ | `SourceStatus.stale`・`fetchedAt`。要件の条件の書き方と `stale` の意味がずれている（下の「食い違い」） |
| 9.1〜9.5 | 設定ファイル、同梱の既定、起動時の検証 | 🆕❓ | 型は `ConditionsProperties` と同じ。種別ごと・潮回りごとの入れ子の値の既定と検証の書き方は調べる |
| 10.1 | 一覧の近くの出典（重複なし） | ✅🆕 | 各釣り場の `MarineConditions.attributions` を集めて重複を除く |
| 10.2 | フッターの出典 | ✅ | 共通レイアウトが常に出す |
| 11.1 | 枠を先に出し、一覧を後で読み込む | 🆕❓ | `hx-trigger="load"` の型は未使用 |
| 11.2 | 同時に要求する釣り場数の上限 | 🆕⚠️ | `MarineConditionsService` は 1 回の呼び出しの中で 3 つの取得を仮想スレッドで並行に行う。comparison 側で釣り場ごとに並行にし、セマフォなどで上限を守る |
| 11.3 | 1 回の表示につき 1 釣り場 1 回 | ⚠️❓ | どの期間で `get()` を呼ぶかによる（下の「調べること」） |
| 11.4 | 読み込みの失敗と再読み込み | ✅ | 共通の htmx 設定とエラーの部分 HTML。ただし再読み込みは画面全体を読み直す（`window.location.reload()`） |

#### 要件・用語集との食い違い（design の前にそろえたい）
1. **「予報地点」**: 要件 8.1・8.2 は「波の予報地点」と書くが、conditions の用語集は同じものを「波の格子点」「格子点」「遠方の格子点」と呼ぶ。naming.md は「ほかのコンテキストの語はそのコンテキストのファイルを見る」とするので、要件の語を「格子点」に直すか、表示の文言だけを「予報地点」にするかを決める
2. **「古いデータ」の条件**: 要件 8.4 は「予報の失効時刻（保存期限）を過ぎ、失効した予報で代用した」とする。conditions の `SourceStatus.stale` と用語集の「古いデータ」は「予報を取り直せず（再取得を控えている間か、取得に失敗した後）、保存していた予報で代用した」で、保存期間内の予報でも `true` になる。表示の条件を `stale` に合わせるなら、要件の書き方を直す

#### 食い違いの決着（2026-12-20）
1. **「予報地点」**: 2 つの用語に分ける。「波の予報地点」（今の `WaveGrid`。座標・距離・遠方かどうか）と、「格子点」（`gridPoint`。予報地点の座標）
   - 「格子点」は数値予報で定着した語で、Open-Meteo の命名の誤りではない。応答の `latitude`・`longitude` は、選ばれた格子のマス（MeteoFrance の波のモデルは 1/12 度、約 9 km）の中心。`cell_selection=sea`（既定）は周り 5×5 マスから海のマスを選ぶので、釣り場から数 km〜十数 km 離れることがある
   - 名前が実体と合っていないのは、このアプリの `WaveGrid`（格子ではなく 1 点の情報）。conditions の公開 API の改名（`WaveGrid` → `WaveForecastPoint`）と用語集の改名は、#22（種別:変更、marine-conditions の改訂）で行う。spot-comparison の design は #22 のマージの後に行う
   - 要件 8.1・8.2 は「予報地点」のまま。Boundary Context の「予報格子点」と brief の「格子点」を「予報地点」に直した
2. **「古いデータ」**: 実装（`SourceStatus.stale`）を正とし、要件 8.4 を「予報を取り直せず保存していた予報で代用したデータ（古いデータ）」に直した
   - 理由 1: 「失効時刻を過ぎたか」を comparison が判定するには、conditions の内部の設定（`forecast-ttl`）を知る必要があり、境界を破る
   - 理由 2: 保存期間内でも `stale = true` になるのは、保存していた予報が要求の期間を一部しか含まず、取り直しにも失敗した場合（`CachedForecastSource`）。このとき予報は最新ではないので、警告を出すのが利用者にとって正しい
   - 用語集の「古いデータ」の定義とも一致する

#### 上流の型について気づいたこと
- `MarineConditions.hourly` は期間内の各日 0〜23 時。`daily` の満干は日ごとなので、日付の境目の潮位の動きを判定するには前後の日も要る
- `TideEvent.tideCm` の基準面は `TideInfo.datum`。代替のときは平均海面基準
- `SourceStatus.stale == true` でも `state` は `OK`。取得時刻は `fetchedAt`
- 期間の検証で投げるエラーコード `conditions.out-of-window` は「今日より前」を含むので、日付が変わる直前に開いた画面から日付の切り替えをすると起こり得る（要件 2.9 の既定値への置き換えと一緒に扱う）

---

### 3. 実装の方針の選択肢

#### 案 A: 既存のモジュールを広げる
- spots の画面（`SpotListController`）に比較の一覧を足す、または conditions に採点を足す
- ❌ roadmap と architecture.md の 3 領域の分け方（`comparison` → `spots` / `conditions`）に反する。spots ⇄ conditions の依存を作ることになる。**現実的ではない**

#### 案 B: `comparison` モジュールを新しく作る（上流は変えない）
- 公開 API（入力 port `CompareSpotsUseCase` など）、`domain`（採点・判定・表示名）、`application`（釣り場と条件を集めて組み立てる）、`adapter/out/spots`・`adapter/out/conditions`、`adapter/in/web`、`config`
- 潮位の動き、16 方位、天気コードの表示名もすべて comparison の中に作る
- ✅ steering の型どおり。上流の再検証が要らない
- ✅ 採点を Spring なしで単体テストできる
- ❌ 新しいファイルが多い（概算で本体 30〜40 ファイル）
- ❌ 潮位の動きの判定を comparison が持つことになる。将来ほかの画面でも要るなら、そのとき conditions へ移す

#### 案 C: 案 B に加えて、上流の公開 API を少し足す
- 例: conditions に「潮位の動き」や「天気コードの区分」を足す、spots に比較対象の件数を返すメソッドを足す
- ✅ 潮汐の知識を conditions に集められる
- ❌ 完了済みの spec（marine-conditions）を開き直し、`MarineConditions.SCHEMA_VERSION`・`conditions-data-format.md`・用語集の更新が要る
- ❌ 予習の観点では、下流の都合で上流の公開 API を変える手順の練習にはなるが、今回の要件はそれを必要としていない

---

### 4. 工数とリスク
- **工数: L（1〜2 週間）** — 採点エンジン（項目 7 つ、データなし・範囲に収める・根拠）と入れ子の設定の検証、比較画面（後からの読み込み、URL への反映、セルの詳細）、2 つの上流との結合、E2E テスト。どれも新しく作るものが多い
- **リスク: 中** — 技術は既存と同じで、上流の API もそろっている。ただし htmx の新しい型（後からの読み込み、URL への反映）、潮位の動きの判定のルール、要件 11.3 と期間の選び方、E2E でのサーバー側の外部 API の差し替えに未確定の点がある

---

### 5. design への申し送り

#### 推す方針
**案 B**（`comparison` モジュールを新しく作り、上流は変えない）。理由: 公開 API で要件を満たせ、完了済みの spec を開き直さずに済む。

#### design で決めること
- 入力 port の形: 「比較の一覧を作る」ユースケースが 1 つか、「枠（比較できる日付・選択の解釈）」と「一覧」に分けるか
- `get()` を呼ぶ期間: 選んだ日だけか、前後の日を含めるか、4 日分か。潮位の動きの日付の境目と、要件 11.3（切り替えで外部への要求を増やさない。保存と再利用は conditions に任せる）の両方を満たす形
- 潮位の動きの判定のルール: 「満潮付近・干潮付近」の幅を、採点の「満潮・干潮の前後の時間」と同じにするか、別の設定にするか（要件 9.1 には別の設定がない）。満干の時刻から判定するか、時間別の潮位の差から判定するか
- セルの詳細の出し方: 一覧の応答に埋めて開閉する（`<details>` など）か、htmx で取りに行くか
- 採点の設定の形: `letsgofishing.comparison.*` の入れ子（種別ごと・潮回りごと）、しきい値の順序の検証、同梱の既定を `application.yml` に置くか `@DefaultValue` にするか
- 釣り場ごとの失敗の扱い: `InvalidConditionsQueryException` と想定外の例外を釣り場の行の表示にするか、想定外は一覧全体の 500 にするか（error-handling.md の分類との整合）
- 用語集: `comparison.yaml` に `en`・`code`・`exposure`・`kind`・`scope` を足す。上の食い違い 2 つの扱い

#### 調べること（Research Needed）
- htmx 2.0.x の `hx-push-url` と `hx-replace-url` の違い、戻る・進む操作での履歴の復元（一覧の部分だけを差し替えたとき）
- htmx の `hx-trigger="load"` での後からの読み込みと、読み込み中の表示（`hx-indicator`）
- Spring Boot 4.1 の `@ConfigurationProperties` で、列挙をキーにした `Map`（`SpotType`・`TidePhase`）の束縛と、すべてのキーがそろっていることの検証
- 運用者の設定ファイルの置き方（`spring.config.import: optional:file:...`、`spring.config.additional-location`、環境変数）と ECS での渡し方（deployment.md との整合）
- WMO 天気コードと日本語の表示名の対応（Open-Meteo の説明にあるコードの一覧）
- E2E テストでのサーバー側の外部 API の差し替え: `E2ETestBase` はブラウザの要求だけを差し止める。比較画面はサーバーが Open-Meteo と気象庁を呼ぶので、`letsgofishing.conditions.*-base-url` を WireMock に向けるか、`MarineConditionsUseCase` をテスト用の実装に替えるかを決める
- 釣り場ごとの並行の要求の上限の実装（仮想スレッドとセマフォ）と、`MarineConditionsService` の中の並行（1 釣り場あたり 3 本）を合わせた外部への同時接続数

---

## 設計の調査（2026-12-20、/kiro-spec-design）

### 概要
- **調査の範囲**: 新しいモジュール（`comparison`）と、2 つの上流（spots・conditions）との結合。画面は htmx の新しい型（後からの読み込み、URL への反映）を使う。フル調査を行った
- **前提**: #22（PR #24）で conditions の `WaveGrid` を `WaveForecastPoint` に改名済み。上の「食い違い」は 2 つとも決着している
- **参照したもの**: steering（product・tech・structure・architecture・error-handling・naming・deployment）、kiro-spec-design の rules（design-principles・design-discovery-full・design-synthesis・design-review-gate）、marine-conditions の design.md（書き方と上流の契約）、既存のコード（spots の Web アダプタ、`htmx-setup.js`、`GlobalExceptionHandler`、`ConditionsProperties`、`ModularityTest`、`HexagonalArchitectureTest`、用語集の検査）

### htmx 2.0.11（同梱の WebJar の版）の履歴と後からの読み込み
- 出典: htmx 公式文書（Context7 `/bigskysoftware/htmx` v2.0.11: docs「History Support」、attributes/hx-replace-url、headers/hx-push-url、examples/lazy-load）
- `hx-push-url` は履歴を足す。戻る操作では body のスナップショットを書き戻し、キャッシュにないときは、その URL に `HX-History-Restore-Request: true` を付けて要求し、ページ全体の HTML を期待する。`historyRestoreAsHxRequest` の既定は true で、このとき `HX-Request` も付く
- `hx-replace-url` は `replaceState` で、履歴を増やさない。応答ヘッダー `HX-Replace-Url` は属性より優先され、部分 HTML の URL と違う URL（ページ全体の URL）を載せられる
- 後からの読み込みは `hx-trigger="load"`。要求の間は要求元に `htmx-request` が付き、`.htmx-indicator` が見える
- **設計への影響**: 一覧の部分 HTML（`/comparison/table`）の応答に、`HX-Replace-Url: /comparison?date=…&interval=…&range=…`（解釈した後の値）を付ける。ページ全体（`/comparison`）と部分 HTML の URL を分けるので、`HX-Request` で応答を切り替えない。そのため `Vary` も `historyRestoreAsHxRequest` の変更も要らない

### Spring Boot 4.1 の設定の束縛と外部の設定ファイル
- 出典: Spring Boot 公式文書（external-config「Importing Additional Data」「Relaxed Binding」「@ConfigurationProperties Validation」）
- 入れ子の検証には、構成要素に `@Valid` が要る。`@AssertTrue` のメソッドは、エラーの項目名（`<入れ子のパス>.<メソッド名から is を除いた名前>`）として出る
- 列挙をキーにした `Map` は束縛できるが、キーの欠けを型で防げない。列挙の値ごとに構成要素を持つ `record`（`breakwater`・`rocky`・`surf`）にすると、欠けた値がその項目名でエラーになる
- `spring.config.import: optional:file:./config/comparison.yml` を jar の中の `application.yml` に書くと、ファイルがあれば取り込み元より優先され、なければそのまま起動する。リストは後の設定元が丸ごと置き換え、入れ子の値は項目ごとに上書きになる
- 環境変数での上書きは、大文字や `_` の扱いが崩れやすいので、採点パラメータには向かない（表示上限などの単純な値には使える）

### WMO 天気コード（Open-Meteo）
- 出典: https://open-meteo.com/en/docs 、https://open-meteo.com/en/docs/jma-api
- 0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 97, 99。96・99（ひょう）は一部のモデルだけが返し、それ以外は 95 か 97。JMA のモデルは霧と雷のコードを返さない
- **設計への影響**: 表示名は画面の文言なので `i18n/comparison.properties` に置き（`comparison.weather-code.<コード>`）、ない場合はコードの数値を出す（要件 3.4）。表示名の案は design.md の「天気の表示名」

### 仮想スレッドと同時に要求する数の上限
- 出典: JEP 444（仮想スレッド）、JEP 505（Structured Concurrency、Java 25 では第 5 プレビュー）
- `StructuredTaskScope` はプレビューなので使わない。`Executors.newVirtualThreadPerTaskExecutor()` と `Semaphore` で、同時に呼ぶ釣り場の数を抑える（JEP 444 が勧める方法）

## 設計判断（2026-12-20）

### 判断: 案 B（`comparison` モジュールを新しく作り、上流は変えない）
- ギャップ分析の推奨どおり。spots・conditions の公開 API だけで要件を満たせる

### 判断: 上流の型を comparison の型に写す（腐敗防止層）
- **背景**: architecture.md と `HexagonalArchitectureTest` は、他モジュールの型を `adapter/out/<モジュール名>` の中だけで使うことを求める。ドメインと画面は spots の `SpotType` や conditions の `TidePhase` を使えない
- **採用した案**: comparison の公開 API に、同じ概念の型を同じ英語名で持つ（`SpotType`、`TidePhase`、`TideDatum`、`TideEvent`、`SourceProblem`、`Attribution`）。上流の時間別の値は `HourlyValues` に写す。日別の値・取得状態は domain の型（`DailyValues`、`SourceSnapshot`、`ConditionsSnapshot`）にする。写すのは出力アダプタ（`SpotSourceAdapter`、`ConditionsSourceAdapter`）だけ
- **理由**: 用語集の「1 つの概念に 1 つの英語名」を保つため、写しも同じ英語名にする（用語集の代表の場所は上流のまま）。列挙の写しは `default` のない `switch` 式で網羅し、上流に値が増えたらコンパイルで気づけるようにする
- **トレードオフ**: 型の数が増える（公開 API 約 30）。基幹システムの予習として、腐敗防止層の手間を実際に測る
- **同じ単純名の扱い**（設計レビューの指摘 2、2026-12-20）: 出力アダプタでは comparison の型だけを import し、上流の型は完全修飾名で書く。列挙は `default` のない `switch` 式で写し、`valueOf(name())` を使わない。アダプタのテストで上流の各列挙の全値を確かめる。domain が誤って上流の型を import した場合は `HexagonalArchitectureTest` が落とすので、新しい検査は足さない。写しの名前を変える案（`ComparedTidePhase` など）は、「1 つの概念に 1 つの英語名」に反するので採らない

### 判断: 条件データは比較できる日付の 4 日分をまとめて 1 回で要求する
- **採用した案**: 一覧を 1 回表示するごとに、各釣り場について、比較できる日付の初日から最終日までを期間にして `get` を 1 回だけ呼ぶ。選んだ日付が変わっても要求の期間は変えない
- **理由**:
  - 要件 11.3: 日付を切り替えても同じ期間を要求するので、conditions の保存結果（予報は 4 日分を 1 行、潮位表は年ごと）でそのまま応答でき、外部への要求が増えない
  - 潮位の動き（要件 3.1）と潮が動く時間帯（要件 5.8）は、日付の境目（0 時台・23 時台）で前後の日の満干が要る。4 日分あれば、内側の境目は満干から決まる
  - 潮位のソース（気象庁か代替か）は「要求の期間の全日」で決まる（marine-conditions 要件 5.3）。期間を固定すれば、日付を切り替えても同じ釣り場のソースが変わらない
- **トレードオフ**: 4 日のうち 1 日でも潮位表が欠けると、4 日とも代替の潮位になる（年末に翌年の潮位表がない場合など）。比較画面としては、日付で基準面が入れ替わらないほうが誤解が少ない

### 判断: 選択（日付・表示間隔・表示範囲）の解釈はドメインで行い、入力 port は文字列を受け取る
- **背景**: 要件 2.9 は「不正な項目を既定値に置き換えて表示し、無効だったことを示す」。Spring MVC の型変換に任せると、`GlobalExceptionHandler` が `TypeMismatchException` を 400 にしてしまう
- **採用した案**: `CompareSpotsUseCase.resolveSelection(SelectionInput)` が文字列のまま受け取り、ドメインの `SelectionResolver` が読み、範囲を確かめ、既定値に置き換えて、無効だった項目を返す
- **既定値**: 日付は翌日（要件 2.2）、表示間隔は 1 時間ごと、表示範囲は日中（要件にない。列の数を 15 程度に抑えるため）

### 判断: URL への反映は `HX-Replace-Url`（履歴を増やさない）
- 切り替えのたびに履歴が増えると、戻る操作で選択の途中の状態をたどることになる。要件 2.7・2.8 は「URL に反映し、その URL で開ける」ことだけを求める
- ページ全体（`/comparison`）は、クエリの選択で枠を描き、一覧を後から読み込む。部分 HTML（`/comparison/table`）は常に部分 HTML を返す。URL で役割を分けるので、`HX-Request` による切り替えはしない

### 判断: セルの詳細は一覧の応答に含め、Popover API で開く
- **案**: (1) セルごとに htmx で詳細を取りに行く、(2) 一覧の応答に埋めておき、ブラウザで開閉する
- **採用**: (2)。`<button popovertarget>` と `<div popover>`（HTML の Popover API）を使い、スクリプトを書かない
- **理由**: (1) は詳細を開くたびに条件データの要求が増え、要件 11.3（1 回の表示につき 1 釣り場 1 回）を破る。PC のブラウザ（Chromium・Firefox・Safari 17 以降）は Popover API に対応している
- **トレードオフ**: 応答が大きくなる（10 釣り場 × 24 列で数百 KB）。表示上限と表示間隔で抑えられるので受け入れる

### 判断: 潮位の動きは満干の時刻から決め、「付近」の幅は採点の「満潮・干潮の前後の時間」を使う
- **規則**: 時刻 t が満潮（干潮）の時刻の前後の時間内なら「満潮付近」（「干潮付近」）。そうでなければ、t の次の満干が満潮なら「上げ」、干潮なら「下げ」。次の満干がない（4 日分の最後の満干より後）ときは、前の満干から決める（前が干潮なら上げ）。満干がまったくなければ値なし（「—」）
- **理由**: 要件 9.1 に表示用の幅の設定はない。採点の「潮が動く時間帯」と同じ幅にすると、「満潮付近・干潮付近」のセルと加点されるセルが一致し、利用者が根拠を読み取りやすい
- 代替の潮位のときも、推定の満干で同じ規則を使う（満干が推定値であることは行に出す。要件 4.3）

### 判断: 採点のしきい値は「値がこれ未満なら何点」の段の並びで表す
- 風速・有義波高（種別ごと）・降水量を、同じ形の `ThresholdScale`（`thresholds: [{below, points}]` と、最後のしきい値以上の点数 `pointsAtOrAbove`）で表す（一般化）
- 検証: しきい値は正の値で、厳密に昇順（要件 9.4「順序の誤り」）。風速と降水量は「弱いほど高い」「多いほど低い」（要件 5.2、5.7）ので、点数が増えないこと（非増加）も確かめる。有義波高は要件が単調さを求めない（サーフでは少しの波を好む設定もありうる）ので確かめない

### 判断: 釣り場ごとの取得の失敗は、想定外の例外も行の表示にする
- **背景**: 要件 7.4 は、ある釣り場の条件データが得られなくても他の行を通常どおり出すことを求める。`get()` は外部の障害では例外を投げないが、`InvalidConditionsQueryException`（釣り場の座標が対象範囲の外など）と想定外の例外（DB の接続断など）は投げる
- **採用した案**: `ConditionsSourceAdapter` が、`InvalidConditionsQueryException` を DEBUG で、それ以外の `RuntimeException` を ERROR（スタックトレース付き、1 回）で記録し、「取得できなかった」を返す。共通のハンドラには上げない
- **理由**: error-handling.md「一部だけの失敗」に従う。例外を投げ直さないので、ERROR は捕まえた層で 1 回だけ出す（「1 回だけ出す」の規則と矛盾しない）
- **同期**: error-handling.md の「一部だけの失敗」に、この扱いを足す

### 判断: 用語集の英語名とコード上の場所は、実装のタスクで書く
- **背景**: naming.md は design のフェーズで `en`・`code` を足すとする。しかし用語集の検査は、`en` があればコード上の場所が実在すること（`GlossaryCodeConsistencyTest`）と、`module: null` のコンテキストは `en` を持たないこと（`GlossaryFormatTest`）を求める。コードがない今 YAML に書くと、`./gradlew test` が落ちる
- **採用した案**: 英語名とコード上の場所の対応は design.md の「用語集の差分」の表で承認を受け、YAML（`module`・`scope`・`en`・`code`）への反映は、そのコードを作るタスクと同じ変更で行う
- **規約への反映**（設計レビューの指摘 1、2026-12-20）: naming.md の「用語集の育て方」の design の行に、「モジュールのコードがまだないときは、design.md の表で承認を受け、そのコードを作るタスクで YAML に書く」を足した。YAML を正本とする ADR-0019 の判断は変えない

## 設計の統合（design-synthesis）

### 一般化
- 風速・有義波高・降水量の採点を、同じ形のしきい値の段（`ThresholdScale`）にまとめた
- 「満潮・干潮の前後」と「日の出・日の入りの前後」は、どちらも「ある時刻の前後の時間内か」の判定なので、同じ関数で判定する
- 行に出す警告（遠方の予報地点、欠けているデータの種類、古いデータ、代替の潮位、潮汐データなし）を 1 つの型（`RowNotice`）にまとめ、画面はその並びを出すだけにした

### 作るか、既存のものを使うか
- 採点・判定: 自前で書く（業務ルールそのもの）
- 天気の表示名: `MessageSource`（既存の i18n の仕組み）
- セルの詳細: ブラウザの Popover API（スクリプトなし）
- 並行の要求: JDK の仮想スレッドと `Semaphore`（ライブラリを足さない）
- グラフ: 作らない（要件 4.4・4.5 を構造で満たす）

### 単純化
- 比較画面は DB を持たない（保存は conditions に任せる。要件 11.3）
- 画面の文言・色の区分はドメインに持たない（`ScoreItem` は構造化した根拠を持ち、文にするのは Web アダプタ）
- 入力 port は 2 つのメソッドだけ（`resolveSelection`・`compare`）。枠の表示に上流の呼び出しは要らない
- 選択の既定値（表示間隔・表示範囲）は設定にしない（要件にない）

## リスクと対策
- **初回の表示が遅い**: 保存結果がない日の最初の表示は、釣り場ごとに最大約 10 秒（年をまたぐ潮位表の取得は約 20 秒）かかる。同時に 3 釣り場ずつなら、10 釣り場で最大約 40 秒（年末年始は約 80 秒）。対策: 枠を先に出して読み込み中を示す（要件 11.1）。ALB のアイドルの時間切れ（既定 60 秒）を超えうるのは、年末年始の保存結果がない状態に限る。問題になれば、事前取得のバッチ化（error-handling.md「見直すタイミング」）を検討する
- **DB の接続**: conditions の `get` は 1 件あたり DB 接続を同時に最大 3 使う。同時に要求する釣り場数の既定を 3 にし、HikariCP の既定のプール（10）に収める
- **日付の変わり目**: 0 時をまたいで開いたままの画面から切り替えると、比較できる日付が前日を含む。一覧の要求ごとに選択を解釈し直し、範囲外なら既定値に置き換えて示す（要件 2.9）
- **応答の大きさ**: セルの詳細を一覧に含めるので、10 釣り場 × 24 列で数百 KB になる。表示上限の既定（10）で抑える

## 改訂の設計（2026-12-24、#30、要件 9.6、/kiro-spec-design）

### 概要
- 種類: 既存の spec の拡張（軽い調査）。新しいライブラリ・外部の接続・設定キーはない
- 参照したスキルと指針: kiro-spec-design の `design-discovery-light.md`（拡張点と既存の型の確認）、`design-synthesis.md`、`design-review-gate.md`

### 調査
- `ComparisonProperties.Display.isDaytimeStartBeforeEnd`（`@AssertTrue`）が、項目どうしの関係の検査の既存の型。報告には `display.daytimeStartBeforeEnd` の名前と、理由の文の設定キー（`daytime-start`・`daytime-end`）が出る。`docs/operations/comparison-settings.md` はこの形で読み方を説明している
- `TimeSlotSelector.select` の候補は「時が `interval.hours()` の倍数」、日中は「開始以上・終了以下」。列が 0 個になるのは、この 2 つの条件を同時に満たす正時がないとき（例: 07:00〜08:00 × 3 時間ごと）
- `DisplaySettings` は設定の検証と同じ不変条件（開始 < 終了）を `IllegalArgumentException` で重ねて持つ。テストで `DisplaySettings` を作る箇所はすべて 05:00〜19:00 など列のある日中で、不変条件を足しても壊れない

### 判断: 列があるかの判定は `TimeSlotSelector` に置き、設定の検証と不変条件から使う
- 選択肢: (A) `ComparisonProperties` の中で倍数と範囲を計算し直す、(B) `TimeSlotSelector.select` を仮の日付で呼んで空かを見る、(C) `TimeSlotSelector.hasDaytimeSlot(interval, start, end)` を足す
- 採用: C。A は列の選び方の正本が 2 つになり、選び方を変えたときに検証だけずれる。B は `DisplaySettings` を作る必要があり、作る前の値（未検証の `maxSpots` など）を検証する場面で使えない
- 表示間隔は `TimeInterval.values()` を回す（一般化: 「どの表示間隔でも」を値の列挙に任せ、表示間隔を足しても漏れない）

### 判断: 開始が終了より前でないときは、新しい検査を通す
- 1 つの誤りに 2 つのエラーを出すと、運用者が直す項目を取り違える。既存の検査（未設定は個別の検証に任せる）と同じ方針

### 単純化
- 新しいコンポーネント・ファイル・設定キーは作らない。`@Constraint` の独自の注釈も作らない（使う場所が 1 つで、既存の `@AssertTrue` の型で足りる）

### リスク
- 既存の運用者の設定が、更新後に起動しなくなることがある（日中が短い設定）。それが要件 9.6 の目的なので、`docs/operations/comparison-settings.md` に検証と直し方を書いて対処する

## 改訂の設計（2026-12-27、風速の危険度・体感温度・複数の方位、/kiro-spec-design）

### 概要
- 種類: 既存の spec の拡張（軽い調査）。新しいライブラリ・外部の接続・DB の変更はない。設定キーは `scoring.wind-speed` を `scoring.wind-danger` に置き換え、`scoring.wind-direction` に 2 つ足す
- 参照したスキルと指針: kiro-spec-design の `design-discovery-light.md`（拡張点と既存の型）、`design-synthesis.md`、`design-review-gate.md`、`design-principles.md`（設計に意味のある値を書かず意図を書く）
- 入力: requirements.md の改訂（2026-12-27）、brief.md「追加の検討」（2026-12-25 discovery）、要件の段階で利用者が決めた 4 点（危険度で風速の採点を置き換える、最大瞬間風速は段階ごとのしきい値で高いほうを採る、強い追い風は風速で判定する、採用の順は点数・関係・値）

### 調査
- 上流はどちらも提供済み: conditions の `HourlyConditions#temperatureC`（marine-conditions の改訂、地上 2 m の気温）、spots の `SpotView#seawardBearingsDeg`（1〜4 つ、値の小さい順、重複なし）。comparison は `SpotSourceAdapter` で移行用の `seawardBearingDeg()` を呼んでいる唯一の箇所（`SpotSourceAdapter.java:37`）
- 風向の関係は `ComparisonAssembler`（セルの表示）と `ReferenceScorer`（採点）が別々に `WindRelationRule.judge` を呼んでいる。方位が 1 つなら同じ結果だが、複数の方位では「どの方位を採るか」を 2 か所で決めると食い違いうる
- `Judgement.WindDirection` は `belowMinWindSpeed` の真偽値を持つ。強い追い風を真偽値で足すと、同時に起こらない 2 つの真偽値が並ぶ（#75 で取得状態などから同じ形を取り除いた）
- 改訂前の風速のしきい値（3・5・7・10 m/s 未満の 5 段）は、brief の危険度の 5 段階と段の数が同じ。点数をそのまま段階に当てられる
- Spring Boot の `@ConfigurationProperties` は既定で未知のキーを無視する（`ignoreUnknownFields`）。運用者の設定に `wind-speed` が残っても起動は止まらない

### 判断: 採用した方位は `WindSideSelector` 1 か所で決め、表示と採点の両方が使う
- 選択肢: (A) `ReferenceScorer` が採用し、`ComparisonAssembler` は根拠から関係を読む、(B) 新しい部品 `WindSideSelector` を両方から呼ぶ、(C) `WindRelationRule` に複数の方位の判定を足す
- 採用: B。A は風速が欠けて風向だけあるとき、風向の項目がデータなしになり関係が得られない（3.2 は関係を表示する）。C は 1 つの方位との関係（角度の規則）と、点数を比べて選ぶ規則（重み・強い追い風・同点の順）という変更理由の違うものを 1 つにする
- 風速が欠けたときは全方位を 0 点として同じ順で選ぶ。点数がないので、関係の順（追い風・横風・向かい風）と値の順だけで決まる

### 判断: 危険度は `ThresholdScale` を使わず `WindDangerScale` を作る
- `ThresholdScale` は「値 → 点数」だけで、段階そのものを返さない。危険度は段階名を表示し（12.6、12.7）、2 つ目のしきい値（最大瞬間風速）を持つ
- 一般化: 段階は列挙 `WindDangerLevel`（宣言の順が低い順）にし、しきい値・点数は段階をキーにする。段階の数を増やすのは列挙と設定の `record` を変えるときだけで、判定の処理は変えない
- しきい値は「その段階に入る下限」（以上）で持つ。brief の表が「4〜5 m/s は釣行の目安上限」のように下限で段階を決めているため。境目ちょうどは上の段階（`ThresholdScale` の「ちょうどは次の段」と同じ向き）

### 判断: 既定値
- 風速の下限 4・6・8・10 m/s: brief の表（0〜3・4〜5・6〜7・8〜9・10 以上）。予報の風速は小数なので「4 以上」で切る（3.9 は安全・快適）。改訂前（3・5・7・10 未満）から境目が 1 m/s ずつ上がる。採点の結果が変わることは要件 5.2 の改訂の意図どおり
- 最大瞬間風速の下限 6・8・10・15 m/s: brief の例（平均 6・最大瞬間 10 → 要警戒・撤収検討）を満たし、最大瞬間風速が平均の 1.5〜2 倍近くになる（brief）ことから、平均が段階の下限にあるだけで常に引き上がらないよう、各段階の風速の下限より大きくした。「極めて危険・即中止」は突風だけで即中止にする強さとして 15 にした
- 点数 15・5・−5・−20・−35: 改訂前の風速の 5 段の点数をそのまま当てた（スコアの水準を大きく変えない）
- 強い追い風 8 m/s・−10: brief の「要警戒・撤収検討」（落水の危険が高まる）の下限にそろえた。6〜7 m/s の追い風は投げやすさの利点があり、減点に切り替えるのは落水の危険からにする。点数は向かい風の既定と同じ大きさ
- いずれも運用者が設定で変えられる（9.1）。実際の釣行の感覚と合わなければ設定で直す

### 判断: 体感温度は整数にして domain で丸める
- 要件 13.2 の四捨五入を、画面の数値の書式（Thymeleaf の `#numbers.formatDecimal` は `DecimalFormat` の丸めに依存する）ではなく domain の `BigDecimal` の `HALF_UP`（0 から遠い側）で行う。負の体感温度（−2.5 → −3）でも日本語の「四捨五入」の普通の読みに合う
- 係数（1 ℃ / (m/s)）は要件 13.1 が決めた値なので設定にしない

### 判断: `Judgement.WindDirection` の真偽値を列挙 `WindPointsReason` に置き換える
- 下限未満と強い追い風は同時に起こらない（強い追い風の風速は下限以上を設定の検査で守る）。1 つの列挙にすれば、画面の説明の分岐も列挙の網羅になる

### 単純化
- 体感温度・危険度のための採点項目は足さない（体感温度は採点しない 13.5、危険度は風速の項目の点数の決め方）。根拠は今までどおり 7 項目
- 方位が 2 つ以上のときだけ併記する判断は画面に置き、domain は常に採用した方位を返す（行に方位の並びを持たせ、テンプレートが件数で分ける）
- `WindRelationRule` は変えない

### リスク
- 既定値の変更で、同じ条件のスコアが改訂前と変わる（風速 3〜4 m/s で +15 になるなど）。要件の改訂の意図どおりだが、利用者には改訂の後にスコアの水準が少し変わることを伝える
- 運用者の `config/comparison.yml` の `wind-speed` は黙って無視される。`docs/operations/comparison-settings.md` に書き換え方を書く
- spots の方位の改訂と同じリリースで出す必要がある（spot-registry design「移行の段階」）

## 参照（設計）
- [htmx: hx-replace-url](https://htmx.org/attributes/hx-replace-url/)、[htmx: History Support](https://htmx.org/docs/#history)、[htmx: Lazy Loading](https://htmx.org/examples/lazy-load/)
- [Spring Boot: Externalized Configuration](https://docs.spring.io/spring-boot/reference/features/external-config.html)
- [Open-Meteo: Weather Forecast API（WMO Weather interpretation codes）](https://open-meteo.com/en/docs)
- [JEP 444: Virtual Threads](https://openjdk.org/jeps/444)、[JEP 505: Structured Concurrency (Fifth Preview)](https://openjdk.org/jeps/505)
- [MDN: Popover API](https://developer.mozilla.org/en-US/docs/Web/API/Popover_API)
