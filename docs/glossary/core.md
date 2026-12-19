# 共通（core）

> この文書は生成物です。手で直さず、正本の `core.yaml` を直して `./gradlew generateGlossaryDocs` を実行してください。

- モジュール: `com.letsgofishing.core`
- この語を持つ spec: spot-registry
- 使わない語を照合する既定の範囲:
  - パッケージ: `com.letsgofishing.core`
  - 設定キーの接頭辞: `letsgofishing.web`
  - テーブル: なし

## 用語

| 日本語 | 英語名 | 種類 | 定義 | 公開の範囲 | コード上の場所 | 使わない語 | 旧名 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 利用者 | なし（コードに名前を持たない） | 概念 | このアプリを使う人。自分と少人数の信頼できる釣り仲間で、ログインや利用者登録はない。全員が同じ釣り場の一覧を見て、同じように変えられる。釣り場を登録・編集・削除して一覧と地図で見るほか、比較画面で比較対象の釣り場の条件と参考スコアを見比べ、いつどこへ釣りに行くかを自分で決める | 内部 |  |  |  |
| 座標 | `Coordinates` | 概念 | 地球上の地点を表す緯度と経度の組（度）。緯度は -90〜90、経度は -180〜180 の範囲に限る。各モジュールが共有する | 内部 | `java:com.letsgofishing.core.Coordinates` |  |  |
| 緯度 | `latitude` | 概念 | 座標の南北の位置（度）。北が正で、-90〜90 | 内部 | `java:com.letsgofishing.core.Coordinates#latitude` |  |  |
| 経度 | `longitude` | 概念 | 座標の東西の位置（度）。東が正で、-180〜180 | 内部 | `java:com.letsgofishing.core.Coordinates#longitude` |  |  |
| アプリのタイムゾーン | `AppTime` | 概念 | アプリが日付と時刻を扱うときのタイムゾーン（Asia/Tokyo）。暦日の境目もこのタイムゾーンで決める | 内部 | `java:com.letsgofishing.core.AppTime`<br>`java:com.letsgofishing.core.AppTime#ZONE` |  |  |
| 業務ルールの違反 | `BusinessException` | 概念 | 入力や操作が業務ルールに合わないこと（例：釣り場の名前の重複）。各モジュールの公開 API が、エラーコードを付けて呼び出し元に知らせる。保存先の障害などの業務ルール以外の失敗は含まない | 内部 | `java:com.letsgofishing.core.BusinessException` |  |  |
| エラーコード | `code` | 概念 | 業務ルールの違反の種類を表す、変えない文字列。「モジュール.内容」の形（例：spots.not-found） | 内部 | `java:com.letsgofishing.core.BusinessException#code` |  |  |
| トップページの遷移先 | `homePath` | 概念 | トップページ（/）を開いた利用者を移す、アプリ内のパス。既定は釣り場の一覧（/spots）。別のホストは指定できない | 運用 | `config:letsgofishing.web.home-path`<br>`java:com.letsgofishing.core.config.LetsGoFishingWebProperties#homePath` |  |  |
| 出典表示 | なし（コードに名前を持たない） | 概念 | すべての画面の共通フッターに出す、データの提供元の 3 つの表記。「© OpenStreetMap contributors」、「Weather data by Open-Meteo.com」（Open-Meteo へのリンクと CC BY 4.0 の表記付き）、「出典：気象庁ホームページ（潮位表）を加工して作成」。提供元の利用条件を守るために出し、後から足す画面にも同じものを出す。地図を出す画面では、地図の上にも「© OpenStreetMap contributors」を出す | 内部 |  |  |  |
