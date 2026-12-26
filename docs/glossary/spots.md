# 釣り場（spots）

> この文書は生成物です。手で直さず、正本の `spots.yaml` を直して `./gradlew generateGlossaryDocs` を実行してください。

- モジュール: `com.letsgofishing.spots`
- この語を持つ spec: spot-registry
- 使わない語を照合する既定の範囲:
  - パッケージ: `com.letsgofishing.spots`
  - 設定キーの接頭辞: なし
  - テーブル: `spot`

## 用語

| 日本語 | 英語名 | 種類 | 定義 | 公開の範囲 | コード上の場所 | 使わない語 | 旧名 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 釣り場 | `Spot` | 概念 | 利用者が登録する海釣りの候補地。名前・位置・種別・海側の方位・メモ・比較対象かどうか・潮位観測地点コードの上書きを持つ。登録した釣り場は、すべての利用者が同じものを見る | 運用 | `java:com.letsgofishing.spots.domain.Spot`<br>`java:com.letsgofishing.spots.SpotView`<br>`java:com.letsgofishing.spots.SpotDraft`<br>`db:spot` |  |  |
| 釣り場の登録 | `register` | 概念 | 利用者が入力した名前・位置・種別・海側の方位（任意でメモと潮位観測地点コードの上書き）で、新しい釣り場を保存すること。名前の長さと重複、日本周辺の範囲、メモの長さ、観測地点コードの形式を確かめる。比較対象の初期値は「含める」 | 内部 | `java:com.letsgofishing.spots.ManageSpotsUseCase#register`<br>`java:com.letsgofishing.spots.domain.Spot#register` |  |  |
| 釣り場の編集 | `revise` | 概念 | 登録済みの釣り場の、識別子以外の項目をすべて入力した値で置き換えること。登録と同じ業務ルールを確かめ直す（名前の重複では、その釣り場自身の名前を除く）。潮位観測地点コードの上書きを空にすると、上書きを解除する | 内部 | `java:com.letsgofishing.spots.ManageSpotsUseCase#revise`<br>`java:com.letsgofishing.spots.domain.Spot#revise` | `update`（完全一致）：改名した元の名前（編集のユースケースのメソッド。4.7）。ドメインの Spot#revise にそろえた。一般語なので完全一致で照合する |  |
| 釣り場の削除 | `delete` | 概念 | 利用者が確認に同意した後、釣り場を保存先から取り除くこと。一覧と地図からも消える。確認を取り消したときは何も変えない | 内部 | `java:com.letsgofishing.spots.ManageSpotsUseCase#delete` |  |  |
| 比較対象の切り替え | `changeComparisonTarget` | 概念 | 一覧画面で、釣り場の比較対象かどうかだけを変えること。ほかの項目は変えず、業務ルールも確かめ直さない | 内部 | `java:com.letsgofishing.spots.ManageSpotsUseCase#changeComparisonTarget` |  |  |
| 釣り場の識別子 | `SpotId` | 概念 | 釣り場を見分ける値（UUID）。登録のときに決まり、編集しても変わらない | 運用 | `java:com.letsgofishing.spots.SpotId`<br>`java:com.letsgofishing.spots.SpotView#id`<br>`db:spot.id` |  |  |
| 釣り場の名前 | `SpotName` | 概念 | 釣り場を呼ぶ名前。前後の空白を除いた 1〜50 文字（コードポイント）で、前後の空白を除いて同じ名前の釣り場は 2 つ登録できない | 運用 | `java:com.letsgofishing.spots.domain.SpotName`<br>`java:com.letsgofishing.spots.SpotView#name`<br>`db:spot.name` |  |  |
| 名前の最大の長さ | `NAME_MAX_LENGTH` | 概念 | 登録・編集で受け付ける釣り場の名前の長さの上限。50 文字（コードポイント） | 内部 | `java:com.letsgofishing.spots.SpotConstraints#NAME_MAX_LENGTH` |  |  |
| 釣り場の名前の重複 | `DuplicateSpotName` | 概念 | 登録・編集しようとした名前と、前後の空白を除いて同じ名前の別の釣り場がすでにあること。編集中の釣り場自身の名前は重複としない | 内部 | `java:com.letsgofishing.spots.DuplicateSpotNameException`<br>`error:spots.duplicate-name` |  |  |
| 釣り場が見つからない | `SpotNotFound` | 概念 | 編集・削除・比較対象の切り替えで指定した識別子の釣り場がないこと（別の利用者がすでに削除した場合など）。他機能が識別子で釣り場を求めたときは、この誤りではなく「該当なし」を返す | 内部 | `java:com.letsgofishing.spots.SpotNotFoundException`<br>`error:spots.not-found` |  |  |
| 保存先の障害 | `SpotStorageException` | 概念 | 釣り場を保存先（DB）に書き込めないこと。業務ルールの違反ではない。登録・編集の保存で起きたときは、保存できなかったことを利用者に伝え、入力した値を保ったままフォームを出し直す | 内部 | `java:com.letsgofishing.spots.SpotStorageException` |  |  |
| 釣り場の位置 | `location` | 概念 | 釣り場の座標（緯度・経度、度）。登録・編集では日本周辺の範囲に限る | 運用 | `java:com.letsgofishing.spots.SpotView#location`<br>`java:com.letsgofishing.spots.domain.Spot#location`<br>`db:spot.latitude`<br>`db:spot.longitude` |  |  |
| 日本周辺の範囲 | `withinJapan` | 概念 | 登録・編集で受け付ける釣り場の位置の範囲。緯度 20〜46 度、経度 122〜154 度。業務ルールなので DB の制約には入れない（保存済みの釣り場を読み出すときは確かめない） | 内部 | `java:com.letsgofishing.spots.domain.Spot#requireWithinJapan`<br>`java:com.letsgofishing.spots.SpotConstraints#LATITUDE_MIN`<br>`java:com.letsgofishing.spots.SpotConstraints#LATITUDE_MAX`<br>`java:com.letsgofishing.spots.SpotConstraints#LONGITUDE_MIN`<br>`java:com.letsgofishing.spots.SpotConstraints#LONGITUDE_MAX` |  |  |
| 釣り場の種別 | `SpotType` | 概念 | 釣り場の岸の形。堤防・磯・サーフの 3 つのどれか 1 つ。表示言語に依存しない識別子と日本語の表記を持つ | 運用 | `java:com.letsgofishing.spots.SpotType`<br>`java:com.letsgofishing.spots.SpotView#type`<br>`db:spot.spot_type` |  |  |
| 堤防 | `BREAKWATER` | 概念 | 釣り場の種別の 1 つ。表示言語に依存しない識別子は breakwater | 運用 | `java:com.letsgofishing.spots.SpotType#BREAKWATER`<br>`db-value:spot.spot_type=BREAKWATER` |  |  |
| 磯 | `ROCKY` | 概念 | 釣り場の種別の 1 つ。表示言語に依存しない識別子は rocky | 運用 | `java:com.letsgofishing.spots.SpotType#ROCKY`<br>`db-value:spot.spot_type=ROCKY` |  |  |
| サーフ | `SURF` | 概念 | 釣り場の種別の 1 つ。表示言語に依存しない識別子は surf | 運用 | `java:com.letsgofishing.spots.SpotType#SURF`<br>`db-value:spot.spot_type=SURF` |  |  |
| 種別の識別子 | `spotTypeId` | 概念 | 表示言語に依存せずに種別を表す英小文字の文字列（breakwater・rocky・surf）。他機能は種別をこの値か列挙で扱い、日本語の表記で判定しない | 内部 | `java:com.letsgofishing.spots.SpotType#id` |  |  |
| 種別の日本語の表記 | `spotTypeLabel` | 概念 | 種別を画面に出すときの日本語（堤防・磯・サーフ） | 内部 | `java:com.letsgofishing.spots.SpotType#label` |  |  |
| 海側の方位 | `seawardBearingDeg` | 概念 | 釣り場の岸から海へ向かう方向。北を 0 度とし、時計回りに増える 0〜359 の整数度（例：南に開けた海岸は 180 度）。1 つの釣り場は 1〜4 つ持つ。風向・波向（その方向から吹いてくる・寄せてくる向き）とは別の概念 | 運用 | `java:com.letsgofishing.spots.domain.SeawardBearing`<br>`java:com.letsgofishing.spots.SpotConstraints#BEARING_MIN_DEG`<br>`java:com.letsgofishing.spots.SpotConstraints#BEARING_MAX_DEG`<br>`java:com.letsgofishing.spots.SpotView#seawardBearingDeg`<br>`db:spot.seaward_bearing_deg` | `bearingDeg`（完全一致）：改名した元の名前（一覧の地図に渡す情報の項目）。「海側」を省くと、どこから見た方位か分からない。新しい名前 seawardBearingDeg に単語の列で含まれるので、完全一致で照合する |  |
| 海側の方位の並び | `seawardBearingsDeg` | 概念 | 釣り場が持つ 1〜4 つの海側の方位。値の小さい順で、同じ値を含まない（値の近さは問わない） | 運用 | `java:com.letsgofishing.spots.SpotView#seawardBearingsDeg`<br>`java:com.letsgofishing.spots.SpotDraft#seawardBearingsDeg`<br>`java:com.letsgofishing.spots.domain.SeawardBearings`<br>`java:com.letsgofishing.spots.adapter.in.web.SpotMapMarker#seawardBearingsDeg`<br>`java:com.letsgofishing.spots.SpotConstraints#BEARINGS_MAX_COUNT`<br>`db:spot.seaward_bearings_deg` |  |  |
| 方位の既定値 | `DEFAULT_BEARING_DEG` | 概念 | 新規の画面と、方位を足したときの初期値。180 度（南） | 内部 | `java:com.letsgofishing.spots.SpotConstraints#DEFAULT_BEARING_DEG` |  |  |
| メモ | `memo` | 概念 | 利用者が釣り場に付ける自由な書き込み。任意で、1000 文字（コードポイント）以下。空白だけならなしにする。ログには出さない | 運用 | `java:com.letsgofishing.spots.SpotView#memo`<br>`db:spot.memo` |  |  |
| メモの最大の長さ | `MEMO_MAX_LENGTH` | 概念 | 登録・編集で受け付けるメモの長さの上限。1000 文字（コードポイント） | 内部 | `java:com.letsgofishing.spots.SpotConstraints#MEMO_MAX_LENGTH` |  |  |
| 比較対象 | `comparisonTarget` | 概念 | 釣り場を、釣り場の比較（spot-comparison）に含めるかどうか。新規登録の初期値は「含める」。一覧画面で釣り場ごとに切り替えられる | 運用 | `java:com.letsgofishing.spots.SpotView#comparisonTarget`<br>`java:com.letsgofishing.spots.FindSpotsUseCase#findComparisonTargets`<br>`db:spot.comparison_target` |  |  |
| 潮位観測地点コードの上書き | `tideStationCode` | 概念 | 釣り場の潮位を取る気象庁の潮位観測地点を、利用者が指定するときの地点記号。入力は前後の空白を除いた英字・数字の 2 文字を受け付け、英小文字は英大文字にそろえて保存する（保存する値は英大文字・数字の 2 文字）。空欄なら上書きなし（編集では解除）で、そのときは conditions が最寄りの観測地点を選ぶ。形式だけを確かめ、その地点が実在するかは確かめない | 運用 | `java:com.letsgofishing.spots.SpotView#tideStationCode`<br>`java:com.letsgofishing.spots.domain.TideStationCode`<br>`java:com.letsgofishing.spots.SpotConstraints#TIDE_STATION_CODE_PATTERN`<br>`db:spot.tide_station_code` |  |  |
| 名前順 | `BY_NAME` | 概念 | 釣り場の並び順。名前を日本語の照合順序で比べ、同じ順位なら識別子で決める。一覧と、他機能に渡す釣り場の一覧はいつもこの順 | 内部 | `java:com.letsgofishing.spots.domain.SpotOrder#BY_NAME` |  |  |
| 地図の初期範囲 | `initialMapExtent` | 概念 | 位置が決まっていない地図（位置が未指定の新規登録画面と、釣り場が0件の一覧画面）を開くときの範囲。まず日本全体を表示し、利用者の現在地が属する都道府県の区域が決まれば、その区域の全体が収まる範囲へ移す。現在地を使えないとき（許可されない、取得できない、10秒以内に取得できない、どの都道府県にも属さない、先に利用者が地図を操作した）は日本全体のまま。比較画面の「表示範囲」（終日 / 日中）とは別の語 | 運用 | `java:com.letsgofishing.spots.FindInitialMapExtentUseCase#findInitialMapExtent`<br>`java:com.letsgofishing.spots.MapExtent` |  |  |
| 都道府県の区域 | `PrefectureArea` | 概念 | 地図の初期範囲を決める単位。ふつうは都道府県の全体。本土から遠く離れた島々を持つ都道府県（東京都、鹿児島県、沖縄県）では、本土の側と遠く離れた島々（伊豆諸島、小笠原諸島など）を別の区域に分ける。現在地を含む区域の全体が収まる範囲で地図を開く | 内部 | `java:com.letsgofishing.spots.domain.PrefectureArea` |  |  |
| 現在地 | `currentLocation` | 概念 | 利用者のブラウザが示す、利用者がいまいる地点。地図の初期範囲を決めるためだけに使い、保存せず、釣り場の属性にも加えない | 運用 | `java:com.letsgofishing.spots.adapter.in.web.CurrentLocationForm` |  |  |
