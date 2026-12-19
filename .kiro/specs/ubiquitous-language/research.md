# 調査とギャップ分析: ubiquitous-language

## ギャップ分析（2026-12-16）

### 要約
- 用語集の仕組み（正本・生成・検査・命名の規約）は、まだ何もない。一方で、文書を読んで公開 API と照合するテスト（`ConditionsDataFormatDocumentTest`）、文書の表とコードの一致を確かめるテスト（`TidePhaseTableTest`）、生成専用の Gradle タスク（`generateArchitectureDocs`）という、流用できる型がそろっている
- 業務の概念は core・spots・conditions で約 70 語。外部契約に当たる名前は今のところない（リリース前、外部連携なし）
- 名前の揺れの候補は 23 件見つかった。ただし全部が「揺れ」ではなく、別の概念を正しく別名で呼んでいるもの（例: 取得状態 `SourceState` と潮位のソース `TideSource`）も含まれる。design で 1 件ずつ「直す／定義を書き分けるだけ／直さない」に仕分け、英語名の案を一覧で承認してもらう必要がある
- 要件の側で決め直しが要りそうな点が 2 つある（「古い」の意味、制約名の規則と `pkey`）。下の「要件への影響」を参照
- 推奨は Option C（新しい仕組みは新規に作り、改名は既存のコードを直す）。規模は M〜L、リスクは中

### 1. 今の状態

**業務の概念（約 70 語。語ごとの英語名と場所は「付録」を参照）**

| コンテキスト | 主な語 | 範囲 |
|---|---|---|
| core | 座標、アプリの時間帯、業務例外・エラーコード、トップページの遷移先 | 公開 API、設定キー |
| spots | 釣り場、名前、位置、種別、海側の方位、メモ、比較対象、潮位観測地点コード、日本周辺の範囲 | 公開 API、DB の列と値、URL |
| conditions | 条件データ、期間、時間別・日別の条件、風・波・うねり・潮位の各値、満干、日の出入り、月齢、潮回り、取得状態、古いデータ、理由、格子点、潮位のソース・基準面、観測地点、選ばれ方、潮位表、予報、保存期間、許容期間、控える期間、取得時刻、出典 | 公開 API、設定キー、DB の列と値、ログ |

**流用できる仕組み**
- `ConditionsDataFormatDocumentTest`: ArchUnit の `ClassFileImporter` で公開 API の型・項目・列挙値を集め、文書に現れるかを片方向で検査する。用語集の「英語名がコードに実在する」は、この逆向き（用語集 → コード）の検査として作れる
- `TidePhaseTableTest`: 文書の表を読んでコードと突き合わせる
- `generateArchitectureDocs`（build.gradle.kts:109-171）: タグ付きのテストを Test 型のタスクで動かして生成物を書き出し、改行を LF にそろえる。ただし生成物と commit 済みの内容のずれは検査していない

**依存**
- YAML: `org.yaml:snakeyaml:2.6` が Spring Boot 経由の推移的な依存として入っているだけ。`jackson-dataformat-yaml` はない
- Jackson は 3 系（`tools.jackson.core:jackson-databind:3.1.8`）
- JSON Schema の検査のライブラリはない

**AI への提示の経路**
- `CLAUDE.md:65` の「既定のファイル」に steering を足せる
- cc-sdd のスキル（kiro-spec-design、kiro-impl、kiro-spec-requirements）は「Core steering context: product.md, tech.md, structure.md」を直書きしている。CLAUDE.md は常にコンテキストに入るので、CLAUDE.md の「既定のファイル」に足せば読まれる見込みは高いが、スキルの記述とは食い違ったままになる

**DB の識別子**
- V1〜V3 のテーブル・列・制約の識別子は、すべて `^[a-z][a-z0-9_]*$` に合う。引用符付きの識別子はない
- 予約語は大文字、CHECK の値も大文字の文字列で、V3 には日本語の地点名の INSERT が 239 行ある。行全体に正規表現を当てると誤検出するので、識別子だけを取り出す必要がある

### 2. 名前の揺れの候補（23 件）の仕分けの見込み

| 区分の見込み | 件 | 例 |
|---|---|---|
| 直す（同じ概念に複数の名前） | 1、2、4、5、6、7、11、13、19、20 の一部、21 | 控える期間（failure-backoff / BACKING_OFF / retryNotBefore）、ソース名（jma-tide / jma-tide-table）、保存期間（ttl / fresh）、保存期間と保存期限、掲載なし（NOT_PUBLISHED / not-found）、地点記号（code / stationCode / tideStationCode）、気象予報のソース名（forecast / weather）、理由（problem / reason / fallbackReason） |
| 意味をそろえる（同じ語に 2 つの意味） | 3、10、12、16、23 | 古い（stale）、Marine（条件データ全体と海洋予報）、source（表示名・列挙・ログ名・年版）、`_min`（分と最小値） |
| 定義を書き分けるだけで直さない見込み | 8、9、14、15、17、18、22 | `station` の略、waves と marine、bearing と direction（海側の方位と風向は別の概念）、略語 `lat_key`、extrema |

どの区分にするか、英語名を何にするかは design で 1 件ずつ決め、一覧で承認を得る（要件 5.1）。

### 3. 要件への影響（design の前に確認が要る）
- **「古い」の意味（要件 5.2 の必須の 1 件）**: marine-conditions の requirements・design（SourceStatus の Javadoc、conditions-data-format.md:171）は「保存期間切れの古いデータ」だが、実装は「控える期間内や失敗の後に保存結果で代用したら、保存期間内でも古い」。振る舞いを変えない（要件 5.5）なら、文書の側を実装に合わせることになる。marine-conditions の requirements（承認済み）の文言の変更を伴うかもしれない
- **制約名の規則（要件 4.4）**: 既存の制約名は PostgreSQL の既定の命名で、主キーは `<表>_pkey`（列名を含まない）。要件 4.4 の「テーブル・列・種類の順」と合わないので、主キーと一意制約の扱いを規則に書き足すか、要件の文言を直す必要がある

### 4. 実装の進め方の選択肢

**Option A: 既存の仕組みを広げる**
- `ConditionsDataFormatDocumentTest` を用語集の検査に育て、`generateArchitectureDocs` に用語集の生成を足す
- ✅ 新しいファイルが少ない
- ❌ conditions 専用のテストに全コンテキストの責務が混ざる。構成図の生成と用語集の生成は変更の理由が違う

**Option B: 新しく作る**
- 用語集の読み込み・スキーマ検査・生成・コードとの照合を、新しいテストと Gradle タスクとして作る。改名は別のタスクで行う
- ✅ 責務がはっきりする。基幹システムへ持ち出しやすい
- ❌ 既存の文書テストと検査が一部重なる

**Option C: 混合（推奨）**
- 用語集の仕組み（正本の読み込み、スキーマ、生成、照合、DB の識別子の検査）は新しく作る
- 改名は既存のコード・設定・文書を直し、DB の値は V4 で移す
- `ConditionsDataFormatDocumentTest` は残し、役割（形式の文書の網羅）を用語集の検査（用語集の英語名がコードに実在する）と分けて書く
- ✅ 新しい仕組みは独立し、既存の検査も活かせる
- ❌ 2 つの文書テストの役割の違いを、文書に書いておく必要がある

### 5. 規模とリスク
- **規模: M〜L（4〜8 日相当）**。仕組みの部分は既存の型があり M。改名は公開 API・設定キー・DB・文書にまたがり、件数の確定次第で L になる
- **リスク: 中**。改名は振る舞いを変えないので、710 件のテストが安全網になる。不確かなのは、照合の精度（一般語に近い使わない語の誤検出）、YAML と JSON Schema のライブラリの Jackson 3 への対応、V4 の移し方

### Research Needed（design で調べる）
- YAML の読み込み: 推移的な依存の snakeyaml 2.6 を直接使うか、`jackson-dataformat-yaml`（Jackson 3）を足すか。Spring Boot の BOM が版を管理しているか
- JSON Schema の検査: Jackson 3 に対応したライブラリ、ドラフトの版、エラーで用語と項目を示せるか
- 生成とずれの検査の形: 生成をタグ付きのテストのタスクにし、通常の `test` で「生成結果と commit 済みのファイルの一致」を検査するか。改行の正規化
- 照合の単位と方法: クラス名・record の項目・列挙値・設定キー・DB の値・ログの文字列を、クラスファイルの走査（ArchUnit）とソースの文字列検索のどちらで探すか。「コード上の場所」の書き方
- 識別子の切り出し: camelCase・kebab-case・snake_case の分割、コメントや文字列（ログ）を含めるか、一般語の誤検出の避け方
- マイグレーションの識別子の取り出し: 予約語・型名・文字列リテラルを除いて名前だけを取る方法（簡易な解析か、適用後の DB のカタログを引くか）。`pkey` の扱い
- V4 の対象と移し方: DB の値（`forecast_cache.kind` の MARINE、`tide_table_cache.status` の NOT_PUBLISHED など）と列名（`retry_not_before`、`lat_key`、`latitude_min`）。キャッシュの表は空にしてよいが、ADR-0016（後方互換のマイグレーション）とローリング更新との関係をどう書くか（リリース前なので 1 回で済むか）
- 英語名が未定の用語（comparison）の YAML での表し方
- CLAUDE.md に足すだけで、スキルの直書きと食い違ったままで十分か

### 付録: 調査の生データ（2026-12-16）

略記: `C/`=`src/main/java/com/letsgofishing/conditions/`、`S/`=`.../spots/`、`K/`=`.../core/`。範囲の「内」は内部（公開 API を含む）、「運」は運用（設定キー・ログ・DB）。

#### A. 業務の概念

**core**
| 日本語 | 英語名（場所） | 範囲 |
|---|---|---|
| 座標（緯度・経度） | `Coordinates(latitude, longitude)`、DB の `latitude`/`longitude` | 内（公開 API） |
| アプリの時間帯（Asia/Tokyo） | `AppTime.ZONE` | 内 |
| 業務例外・エラーコード | `BusinessException.code` | 内 |
| トップページの遷移先 | `letsgofishing.web.home-path`、`LetsGoFishingWebProperties` | 運 |
| 出典表示（共通フッター） | i18n `core.footer.*` | 内 |

**spots**
| 日本語 | 英語名（場所） | 範囲 |
|---|---|---|
| 釣り場 | `Spot`、`SpotView`、`SpotDraft`、表 `spot`、URL `/spots` | 内・運 |
| 釣り場の識別子 | `SpotId(value)`、列 `id` | 内・運 |
| 名前 | `name`、`SpotName`、`NAME_MAX_LENGTH`、`spot_name_key` | 内・運 |
| 位置 | `location: Coordinates`、列 `latitude`/`longitude` | 内・運 |
| 種別（堤防／磯／サーフ） | `SpotType{BREAKWATER,ROCKY,SURF}`、項目 `type`、列 `spot_type`、CHECK の値 | 内・運 |
| 海側の方位 | `seawardBearingDeg`、`SeawardBearing(valueDeg)`、列 `seaward_bearing_deg` | 内・運 |
| メモ | `memo`、`MEMO_MAX_LENGTH` | 内・運 |
| 比較対象 | `comparisonTarget`、`findComparisonTargets()`、列 `comparison_target`、URL `/spots/{id}/comparison-target` | 内・運 |
| 潮位観測地点コード | `tideStationCode`、`TideStationCode`、列 `tide_station_code` | 内・運 |
| 日本周辺の範囲 | `SpotConstraints.LATITUDE_MIN/MAX` など、i18n `spots.location.out-of-japan` | 内 |
| 名前の重複／釣り場が見つからない | `DuplicateSpotNameException`（`spots.duplicate-name`）、`SpotNotFoundException`（`spots.not-found`） | 内 |
| 名前順 | `SpotOrder.BY_NAME` | 内 |

**conditions**
| 日本語 | 英語名（場所） | 範囲 |
|---|---|---|
| 条件データ／結果の形式の版 | `MarineConditions`、`schemaVersion`、`SCHEMA_VERSION` | 内 |
| 条件データの要求 | `ConditionsQuery(location,startDate,endDate,tideStationCode)` | 内 |
| 期間 | `startDate`/`endDate`、内部は `from`/`to` | 内 |
| 要求の誤り（範囲外の期間・不正な期間・座標が範囲外・地点コードの形式） | `conditions.out-of-window`/`invalid-period`/`out-of-area`/`invalid-station-code` | 内 |
| 時間別・日別の条件 | `HourlyConditions`、`DailyConditions` | 内 |
| 風速・風向・最大瞬間風速・降水量・天気コード | `windSpeedMs`、`windDirectionDeg`、`windGustMs`、`precipitationMm`、`weatherCode` | 内 |
| 有義波高・波向・波の周期／うねり | `waveHeightM`、`waveDirectionDeg`、`wavePeriodS`、`swellWave*` | 内 |
| 潮位／満潮・干潮／満干が推定値 | `tideCm`、`highTides`/`lowTides`、`TideEvent`、`TideExtremaEstimator`、`tideEventsEstimated` | 内 |
| 日の出・日の入り／月齢／潮回り | `sunrise`/`sunset`、`moonAgeDays`、`TidePhase{OOSHIO,...}`、`TidePhaseTable` | 内 |
| 取得状態／ソースごとの取得状態 | `SourceState{OK,MISSING,FALLBACK}`、`SourceStatus`、`SourceStatuses(weather,waves,tide)` | 内 |
| 取得時刻／古いデータ／理由 | `fetchedAt`、列 `fetched_at`、`stale`、`SourceProblem`（8 値）、`problem`、`fallbackReason`、ログの `reason=` | 内・運 |
| 格子点・距離・遠方の警告／警告距離 | `WaveGrid(gridPoint,distanceKm,farFromLocation)`、`wave-grid-warning-distance-km` | 内・運 |
| 潮汐の情報／潮位のソース／基準面 | `TideInfo`、`TideSource{JMA_TIDE_TABLE,OPEN_METEO_SEA_LEVEL,NONE}`、`TideDatum{TIDE_TABLE_DATUM,MEAN_SEA_LEVEL}` | 内 |
| 潮位観測地点／選ばれ方／観測地点マスタ／地点記号 | `TideStation`、`TideStationRef`、`StationSelection{SPECIFIED,NEAREST,NONE}`、表 `tide_station`、`code`/`stationCode`/`station_code` | 内・運 |
| 選択上限距離／一覧表の年版 | `station-max-distance-km`、列 `source_year` | 運 |
| 潮位表／潮位表の状態／掲載なしを記録する期間 | `TideTableYear`、表 `tide_table_cache`、値 'FOUND','NOT_PUBLISHED','FAILED'、`tide-not-found-ttl` | 内・運 |
| 予報（気象・海洋）／同じ地点のキー／予報の取得期間（旧称: 取得の窓） | `ForecastKind{WEATHER,MARINE}`、`WeatherSeries`、`MarineSeries`、`ForecastKey`、列 `lat_key`/`lon_key`、`ForecastWindow`、列 `window_start` | 内・運 |
| 保存期間／許容期間／控える期間／最後の失敗時刻／時間切れ | `forecast-ttl`・`isFresh`、`stale-allowance`、`failure-backoff`・`BACKING_OFF`・`retryNotBefore`、列 `last_failed_at`、`http-timeout` | 内・運 |
| 出典情報 | `Attribution(source,text,link,license)`、`SourceAttributions` | 内 |
| 外部ソースのログ名 | `open-meteo-forecast`、`open-meteo-marine`、`jma-tide`、`jma-tide-table` | 運 |

#### B. 名前の揺れの候補（件数は src/main・src/test・docs・spec・steering の grep の件数）

| # | 揺れ | 代表的な場所 | 範囲 |
|---|---|---|---|
| 1 | 控える期間 = `failure-backoff`、`BACKING_OFF`、`retryNotBefore` | application.yml:48、SourceProblem、CachedForecastSource:155,175、V2 の `retry_not_before` | 設定キー、公開 API、DB の列 |
| 2 | ソース名 `jma-tide` と `jma-tide-table` | JmaTideTableClient:29、TideTableSource:205、テストのフィクスチャ名 `jma-tide-MR-2026.txt` | ログ、テスト |
| 3 | stale の 2 つの意味 | SourceStatus:12・conditions-data-format.md:171（保存期間切れ）と CachedForecastSource:29,190（代用したら true） | 公開 API、文書 |
| 4 | 保存期間 = `forecast-ttl` と `isFresh` | CachedForecastSource:141,161 | 設定キー、内部 |
| 5 | 保存期間と保存期限（日本語） | spot-comparison requirements 8.4 | 文書 |
| 6 | 掲載なし = `NOT_PUBLISHED` と `tide-not-found-ttl`。日本語も「存在しない」「掲載なし」「記録期間」 | application.yml:50、TideTableSource:39,162 | 設定キー、DB の値、公開 API |
| 7 | 地点記号 = `code`、`stationCode`、`station_code`、`tideStationCode`、`tide_station_code`。日本語も「地点記号」「地点コード」「観測地点コード」 | TideStation、tide_station、tide_table_cache、ConditionsQuery | 公開 API、DB の列、エラーコード |
| 8 | 潮位観測地点 = `TideStation` と `station`（tide を省く） | TideInfo.station、StationSelection、NO_STATION_NEARBY | 公開 API、設定キー、ログ |
| 9 | 波 = `waves`、`marine`、`wave` | SourceStatuses.waves、ForecastKind.MARINE、WaveGrid | 公開 API、DB の値、設定キー |
| 10 | Marine の 2 つの意味（条件データ全体と海洋予報） | MarineConditions と MarineSeries・ForecastKind.MARINE | 公開 API、DB の値 |
| 11 | 気象予報のソース名 `forecast` と `weather` | OpenMeteoWeatherClient:30 と ForecastKind.WEATHER・weather-base-url | ログ、設定キー |
| 12 | source の多義（表示名・列挙・ログ名・年版・origin） | Attribution.source、TideInfo.source、ログ、tide_station.source_year | 公開 API、ログ、DB |
| 13 | 理由 = `problem`、`reason`、`fallbackReason` | SourceStatus.problem、TideInfo.fallbackReason、FetchResult.Failed.reason | 公開 API、ログ |
| 14 | 遠方の警告 = `farFromLocation` と `warning` | WaveGrid、application.yml:52 | 公開 API、設定キー |
| 15 | 略語 `latitudeKey` と `lat_key` | ForecastKey:16、V2 | 内部、DB の列 |
| 16 | `_min` の 2 つの意味（分と最小値）、`deg` と `Degrees` | tide_station.latitude_min、SpotConstraints.LATITUDE_MIN、TideStation.of(latitudeDegrees, ...) | DB の列、内部 |
| 17 | 海側の方位 = `seawardBearingDeg` と `bearingDeg` | SpotMapMarker:17、i18n `spots.*.bearing` | 内部（画面の JSON） |
| 18 | 方位 = bearing と direction | seawardBearingDeg と windDirectionDeg・waveDirectionDeg | 公開 API |
| 19 | 範囲外 = `out-of-area` と `out-of-japan` | InvalidConditionsQueryException、i18n | エラーコード、i18n |
| 20 | 期間 = window と period、from/to と start/end | out-of-window、invalid-period、ForecastWindow、startDate と from | エラーコード、内部 |
| 21 | 時刻 = `checked_at` と `fetchedAt`・`failedAt` | tide_table_cache.checked_at、CachedTideTable | DB の列、内部 |
| 22 | 満干 = highTides/lowTides と extrema | TideExtremaEstimator | 内部 |
| 23 | 「地点」の多義（観測地点と地図上の地点） | spot-registry requirements 1.1 | 文書 |

#### C. spot-comparison の業務の語（★ は spots・conditions と重なる）

| 語 | 要件内の定義に当たる文 |
|---|---|
| 利用者 ★ | 比較画面を見て釣行先を決める人（Introduction） |
| 運用者 ★ | 採点のしきい値・重みなどの設定ファイルを管理する人（conditions では観測地点マスタやキャッシュ設定を管理する人） |
| 比較画面 | 釣り場×時間帯の一覧、1 釣り場 1 行（1.1） |
| 比較対象 ★ | 比較対象に指定されているすべての釣り場（1.1） |
| 表示上限 | 運用者の設定した表示上限までの釣り場だけを表示（1.4） |
| 比較できる日付 | 今日（Asia/Tokyo）から 3 日後までの 4 日（2.1） |
| 時間帯／表示間隔／表示範囲（終日・日中） | 2.3〜2.6 |
| セル | 各釣り場・各時間帯のセル（3.1） |
| 風向（16 方位）★ | 3.1 |
| 潮位の動き（上げ・下げ・満潮付近・干潮付近） | 3.1、4.2 |
| 向かい風・追い風・横風 | 陸側から海側へ吹く風が追い風、海側から陸側が向かい風（5.3） |
| 天気（の表示名）★ | 天気コードに対応する日本語の表示名（3.3） |
| 詳細 | 全条件値とスコアの内訳を画面遷移せずに（3.6） |
| 値の欠け（「—」）／データなし／欠けの印／算出不可 | 3.7、4.6、7.2、7.3 |
| 潮位の基準面 ★、代替値 ★、推定値 ★ | 4.1、4.3 |
| 参考スコア／基準点／採点項目／加点・減点 | 0〜100 の整数。基準点に採点項目ごとの加点・減点を合計し 0〜100 に収めた値（5.1） |
| 種別ごとの重み ★／しきい値／風向の採点の下限の風速 | 5.4〜5.6 |
| 潮が動く時間帯 | 満潮・干潮の時刻の前後の設定された時間内（5.8） |
| 朝まずめ・夕まずめ | 日の出・日の入りの時刻の前後の設定された時間内（5.10） |
| 潮回り ★、潮回りごとの点数 | 5.9 |
| 根拠（スコアの内訳）／範囲に収める | 6.3、6.4 |
| 遠方警告 ★、予報地点 ★（conditions では格子点） | 8.1、8.2 |
| 取得状態 ★、古いデータ ★、保存期限 ★（conditions では保存期間） | 8.3、8.4 |
| 採点パラメータ／設定ファイル／既定の設定 | 9.1、9.3 |
| 同時に要求する釣り場数の上限 | 9.2、11.2 |
| 出典 ★／読み込み中・再読み込み | 10.1、11.1、11.4 |

---

## design のための調査と判断（2026-12-17）

### 使ったスキルと指針
- kiro-spec-design の design-principles・design-synthesis・design-review-gate
- grilling（用語の具体化、期間と期限、改名の規則を、ユーザーとの問答で決めた）

### ライブラリの調査
- **YAML の読み込み**: `tools.jackson.dataformat:jackson-dataformat-yaml`。Spring Boot 4.1.3 の BOM（`jackson-bom.version=3.1.8`）が版を管理するので、版を書かずに 3.1.8 を使う。内部は snakeyaml-engine 3.0.1（YAML 1.2）で、`JsonScalarResolver` の真偽値は `true|false` だけなので `NO`・`ON` は文字列のまま。重複したキーは既定では検出しないので `StreamReadFeature.STRICT_DUPLICATE_DETECTION` を有効にする
- **snakeyaml 2.6 を直接使わない理由**: YAML 1.1 として読み（`NO` が `false` になる）、重複したキーを既定で許す。推移的な依存で、版を自分で管理しない
- **JSON Schema**: `com.networknt:json-schema-validator:3.0.9`（2026-11 公開）。Jackson 3.1.8 に依存し、プロジェクトと版が一致する。ドラフト 2020-12 に対応。`Error.getInstanceLocation()` が JSON Pointer を返すので、用語と項目を示せる。3.0 で API が変わった（`SchemaRegistry`、`Error`）ので、古い記事の例は使わない。`format` は 2019-09 以降は既定で検査しない
- **ほかの候補**: everit-json-schema（org.json に依存、Jackson を使えない）、json-sKema（独自の JSON モデル）は不採用

### 合成の結果
- **一般化**: 「英語名がコードに実在する」と「使わない語が現れない」は、どちらも「識別子の集まりに単語の列があるか」の問題なので、`IdentifierTokens` で共通にする。コード上の場所の書式（`種類:名前`）で種類を分け、照合の材料（クラス、設定キー、文字列リテラル、DB のカタログ）だけを種類ごとに用意する
- **作るか使うか**: YAML とスキーマの検査はライブラリを使う。Markdown の生成と照合は小さいので自作する（汎用の用語集ツールは、コード・DB との照合の要件に合わない）
- **単純化**: DB の照合は、マイグレーションの SQL を解析せず、Flyway を適用した後の DB のカタログを読む（予約語・文字列・適用済みの古い名前の扱いが要らない）。使わない語の例外の仕組みは作らず、範囲と語の選び方で誤検出を避ける。生成は既存の `generateArchitectureDocs` と同じ型にする

### 名前の揺れの仕分け（ユーザーの承認済み）
- 方針: 業界で定着した英語（TTL、stale、backoff、window、timeout）や外部の API の名前は保ち、日本語をその意味に合わせて具体化する。期間と期限を区別し、期限の英語は何の境目かで選ぶ（`expiresAt`、`notBefore`）
- 英語 → 日本語 → 英語と訳し直すと意味が変わることがあった（例: `ForecastWindow` の「毎日ずれる」が `Range` で消える、`retryNotBefore` を `Deadline` にすると意味が逆向きになる）。英語の元の意図を確かめてから判断する
- 結果は design.md の「改名の一覧」。公開 API は変えない
- 要件の修正（承認済み）: 本 spec の 4.4（主キーの制約名）・5.2（控える期間の書き分け）、spot-comparison の 8.4（保存期限 = 予報の失効時刻）
