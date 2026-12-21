# 釣り場の比較（comparison）

> この文書は生成物です。手で直さず、正本の `comparison.yaml` を直して `./gradlew generateGlossaryDocs` を実行してください。

- モジュール: `com.letsgofishing.comparison`
- この語を持つ spec: spot-comparison
- 使わない語を照合する既定の範囲:
  - パッケージ: `com.letsgofishing.comparison`
  - 設定キーの接頭辞: `letsgofishing.comparison`
  - テーブル: なし

## 用語

| 日本語 | 英語名 | 種類 | 定義 | 公開の範囲 | コード上の場所 | 使わない語 | 旧名 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 運用者 | なし（コードに名前を持たない） | 概念 | 採点のしきい値・重みなどを書いた設定ファイルを管理する人。基準点、採点項目のしきい値と点数、釣り場の種別ごとの重み、表示上限、日中の開始・終了の時刻、同時に要求する釣り場数の上限を、プログラムを変えずに設定ファイルで変え、アプリケーションを再起動して反映する。conditions の運用者（潮位観測地点マスタと予報の保存期間などを管理する人）とは管理するものが違う | 内部 |  |  |  |
| 比較画面 | `comparison` | 概念 | 比較対象の釣り場を、釣り場（行）× 時間帯（列）の一覧で並べる画面。1 釣り場 1 行で、釣り場一覧と同じ名前順に並べ、各行に釣り場の名前と種別を出す。共通レイアウトのナビゲーションからリンクする。比較対象の釣り場が 1 件もなければ、一覧の代わりにそのことを伝えるメッセージと釣り場一覧画面へのリンクを出す。この画面から釣り場の登録・編集・削除と比較対象の切り替えはしない | 内部 | `java:com.letsgofishing.comparison.adapter.in.web.ComparisonController` |  |  |
| 表示上限 | `maxSpots` | 概念 | 比較画面に表示する釣り場の数の上限。運用者が設定ファイルで決める。比較対象の釣り場がこれを超えると、上限までの釣り場だけを表示し、表示していない釣り場があることとその件数を出す | 運用 | `config:letsgofishing.comparison.display.max-spots` |  |  |
| 比較できる日付 | `ComparableDates` | 概念 | 比較画面で選べる日付。今日（Asia/Tokyo）から 3 日後までの 4 日。1 度に 1 日分を表示し、日付を指定しないで開くと翌日を表示する。URL で範囲外の日付が指定されたら既定値に置き換え、指定が無効だったことを出す | 内部 | `java:com.letsgofishing.comparison.domain.ComparableDates`<br>`java:com.letsgofishing.comparison.Selection#comparableDates` |  |  |
| 時間帯 | `timeSlots` | 概念 | 比較画面の列。選択した日付の 1 つの時刻に当たり、左から時刻順に並べる。どの時刻を列にするかは表示間隔と表示範囲で決まる | 内部 | `java:com.letsgofishing.comparison.ComparisonTable#timeSlots` |  |  |
| 表示間隔 | `TimeInterval` | 概念 | 列にする時刻の間隔。1 時間ごとか 3 時間ごと。選択した間隔の時刻だけを列にする。切り替えると画面全体を再読み込みせずに一覧部分を更新し、選択をページの URL に反映する | 内部 | `java:com.letsgofishing.comparison.TimeInterval` |  |  |
| 表示範囲 | `TimeRange` | 概念 | 列にする時刻の範囲。終日か日中。選択した範囲に含まれる時刻だけを列にする。切り替えると画面全体を再読み込みせずに一覧部分を更新し、選択をページの URL に反映する | 内部 | `java:com.letsgofishing.comparison.TimeRange` |  |  |
| 終日 | `ALL_DAY` | 概念 | 表示範囲の 1 つ。選択した日付の時刻を、日中に限らずに列にする | 内部 | `java:com.letsgofishing.comparison.TimeRange#ALL_DAY`<br>`config:letsgofishing.comparison.display.daytime-start`<br>`config:letsgofishing.comparison.display.daytime-end` |  |  |
| 日中 | `DAYTIME` | 概念 | 表示範囲の 1 つ。運用者が設定ファイルで決めた開始の時刻から終了の時刻までに含まれる時刻だけを列にする | 運用 | `java:com.letsgofishing.comparison.TimeRange#DAYTIME`<br>`config:letsgofishing.comparison.display.daytime-start`<br>`config:letsgofishing.comparison.display.daytime-end` |  |  |
| セル | `Cell` | 概念 | 1 つの釣り場の 1 つの時間帯の欄。風速（m/s）、風向（16 方位）と向かい風・追い風・横風の別、最大瞬間風速（m/s）、天気の表示名、降水量（mm）、有義波高（m）、潮位の動きと、参考スコアを出す | 内部 | `java:com.letsgofishing.comparison.Cell` |  |  |
| 潮位の動き | `TideMovement` | 概念 | 各セルに出す、その時刻の潮位の動き。上げ・下げ・満潮付近・干潮付近のどれか | 内部 | `java:com.letsgofishing.comparison.TideMovement`<br>`java:com.letsgofishing.comparison.CellConditions#tideMovement` |  |  |
| 16 方位 | `CompassPoint` | 概念 | 北から時計回りに 22.5° ずつに分けた方位（北・北北東・北東 … 北北西）。セルの風向を、その角度を中心から ±11.25° の範囲に含む方位で出す。範囲の境目ちょうどは時計回りの側の方位にする（11.25° は北北東、348.75° は北） | 内部 | `java:com.letsgofishing.comparison.CompassPoint`<br>`java:com.letsgofishing.comparison.CellConditions#windCompassPoint` |  |  |
| 向かい風 | `HEADWIND` | 概念 | 風向と釣り場の海側の方位の関係の 1 つで、海側から陸側へ吹く風。減点し、減点の大きさは釣り場の種別ごとの重みで変える。判定する角度は運用者が設定ファイルで決める | 内部 | `java:com.letsgofishing.comparison.WindRelation#HEADWIND` |  |  |
| 追い風 | `TAILWIND` | 概念 | 風向と釣り場の海側の方位の関係の 1 つで、陸側から海側へ吹く風。加点し、加点の大きさは釣り場の種別ごとの重みで変える。判定する角度は運用者が設定ファイルで決める | 内部 | `java:com.letsgofishing.comparison.WindRelation#TAILWIND` |  |  |
| 横風 | `CROSSWIND` | 概念 | 風向と釣り場の海側の方位の関係のうち、向かい風でも追い風でもないもの。加点も減点もしない。判定する角度は運用者が設定ファイルで決める | 内部 | `java:com.letsgofishing.comparison.WindRelation#CROSSWIND` |  |  |
| 向かい風・追い風・横風を判定する角度 | `windRelationAngles` | 概念 | 風向と釣り場の海側の方位の関係を、向かい風・追い風・横風のどれとみなすかを決める角度。採点パラメータの 1 つで、運用者が設定ファイルで決める | 運用 | `config:letsgofishing.comparison.scoring.wind-direction.head-wind-within-deg`<br>`config:letsgofishing.comparison.scoring.wind-direction.tail-wind-within-deg`<br>`java:com.letsgofishing.comparison.config.ComparisonProperties.WindDirection#isWindRelationAnglesTotalAtMost180` |  |  |
| 天気の表示名 | なし（コードに名前を持たない） | 概念 | 天気コードに対応する日本語の天気の名前。セルにはこの名前で天気を出す。対応する名前がない天気コードは、コードの数値をそのまま出す | 内部 |  |  |  |
| 詳細 | なし（コードに名前を持たない） | 概念 | 利用者がセルを選んだとき、画面遷移せずに出す、そのセルの全条件値（うねりの波高・周期・波向、波の周期・波向、潮位の値を含む）と根拠（スコアの内訳） | 内部 |  |  |  |
| 値の欠け | なし（コードに名前を持たない） | 概念 | 条件値が欠けていること。その値は「—」で表示し、0 として表示しない | 内部 |  |  |  |
| データなし | `NoData` | 概念 | 値がないことを示す表示。ある釣り場の潮汐データがないとき、その釣り場の潮位・満干に出す。採点項目の判定に必要な値が欠けているとき、その項目を加点・減点なしとし、根拠に出す | 内部 | `java:com.letsgofishing.comparison.Judgement.NoData` |  |  |
| 欠けの印 | `partial` | 概念 | 1 つ以上の採点項目がデータなしになったセルの参考スコアに付ける、一部のデータが欠けていることを示す印 | 内部 | `java:com.letsgofishing.comparison.ReferenceScore.Scored#partial` |  |  |
| 算出不可 | `NotScorable` | 概念 | 風速・有義波高・降水量のすべてが欠けている時刻に、参考スコアを算出せず、スコアの代わりに出す表示 | 内部 | `java:com.letsgofishing.comparison.ReferenceScore.NotScorable` |  |  |
| 欠けているデータの種類 | `DataKind` | 概念 | 行の警告で、取得状態が欠損のデータや古いデータを示す区分。気象（風・降水・天気）・波・潮汐のどれか | 内部 | `java:com.letsgofishing.comparison.DataKind` |  |  |
| 行の警告 | `RowNotice` | 概念 | 釣り場の行に出す、データの限界・欠け・鮮度・代替の知らせ。波の予報地点が遠い（距離 km）、欠けているデータの種類、潮汐データなし、潮位の代替（代替の理由）、古いデータ（データの取得時刻）の 5 種類で、この順に並べる | 内部 | `java:com.letsgofishing.comparison.RowNotice`<br>`java:com.letsgofishing.comparison.SpotRow.Compared#notices` |  |  |
| 参考スコア | `ReferenceScore` | 概念 | 各釣り場・各時刻の条件を 1 つにまとめた 0〜100 の整数。基準点に採点項目ごとの加点・減点を合計し、0〜100 の範囲に収めた値。参考値であり、最終的な判断は利用者が下す。スコアを出すすべての箇所に参考値であることを示し、高低を色だけでなく数値でも出す。各釣り場の行では、表示している時間帯のうちスコアが最も高い時間帯を強調する。同じ条件データと同じ採点の設定からは、いつも同じスコアと根拠になる | 内部 | `java:com.letsgofishing.comparison.ReferenceScore` |  |  |
| 基準点 | `baseScore` | 概念 | 採点項目ごとの加点・減点を足し合わせる元の点数。運用者が設定ファイルで決める | 運用 | `config:letsgofishing.comparison.scoring.base-score` |  |  |
| 採点項目 | `ScoringItem` | 概念 | 参考スコアの加点・減点を決める条件ごとの項目。風速（弱いほど高い）、風向と海側の方位の関係（向かい風・追い風・横風）、有義波高（釣り場の種別ごとのしきい値）、降水量（多いほど低い）、潮が動く時間帯、潮回り、朝まずめ・夕まずめ | 内部 | `java:com.letsgofishing.comparison.ScoringItem` |  |  |
| 加点・減点 | `points` | 概念 | 採点項目ごとに、基準点に足す点数と引く点数。判定に必要な値が欠けている項目は加点・減点なし | 内部 | `java:com.letsgofishing.comparison.ScoreBasis#points` |  |  |
| しきい値 | `ThresholdScale` | 概念 | 採点項目の値を区切って点数を決める境目の値。有義波高のしきい値は釣り場の種別ごとに持つ。運用者が設定ファイルで決め、順序が誤っているとアプリケーションの起動時にエラーになる | 運用 | `java:com.letsgofishing.comparison.domain.ThresholdScale` |  |  |
| 種別ごとの重み | `spotTypeWeights` | 概念 | 風向と海側の方位の関係（向かい風・追い風）による加点・減点の大きさを、釣り場の種別（堤防・磯・サーフ）ごとに変える値。運用者が設定ファイルで決める | 運用 | `config:letsgofishing.comparison.scoring.wind-direction.spot-type-weights.breakwater`<br>`config:letsgofishing.comparison.scoring.wind-direction.spot-type-weights.rocky`<br>`config:letsgofishing.comparison.scoring.wind-direction.spot-type-weights.surf` |  |  |
| 風向の採点を行う風速の下限 | `minWindSpeedMs` | 概念 | 風向と海側の方位の関係で採点する、最も弱い風速。風速がこれ未満の時刻は、向かい風・追い風による加点・減点をしない。運用者が設定ファイルで決める | 運用 | `config:letsgofishing.comparison.scoring.wind-direction.min-wind-speed-ms` |  |  |
| 潮が動く時間帯 | `movingTide` | 概念 | 満潮・干潮の時刻の前後の時間内にある時刻。加点する | 内部 | `java:com.letsgofishing.comparison.ScoringItem#MOVING_TIDE` |  |  |
| 満潮・干潮の前後の時間 | `tideEventWindow` | 期間 | 潮が動く時間帯とみなす、満潮・干潮の時刻より前と後の長さ。運用者が設定ファイルで決める | 運用 | `java:com.letsgofishing.comparison.domain.ScoringParameters#tideEventWindow` |  |  |
| 朝まずめ | なし（コードに名前を持たない） | 概念 | 日の出の時刻の前後の時間内にある時刻。加点する | 内部 |  |  |  |
| 夕まずめ | なし（コードに名前を持たない） | 概念 | 日の入りの時刻の前後の時間内にある時刻。加点する | 内部 |  |  |  |
| 日の出・日の入りの前後の時間 | `sunEventWindow` | 期間 | 朝まずめ・夕まずめとみなす、日の出・日の入りの時刻より前と後の長さ。運用者が設定ファイルで決める | 運用 | `java:com.letsgofishing.comparison.domain.ScoringParameters#sunEventWindow` |  |  |
| 潮回りごとの点数 | `tidePhasePoints` | 概念 | その日の潮回り（大潮・中潮・小潮・長潮・若潮）に応じて加点または減点する点数。潮回りごとに運用者が設定ファイルで決める | 運用 | `config:letsgofishing.comparison.scoring.tide-phase-points.ooshio`<br>`config:letsgofishing.comparison.scoring.tide-phase-points.nakashio`<br>`config:letsgofishing.comparison.scoring.tide-phase-points.koshio`<br>`config:letsgofishing.comparison.scoring.tide-phase-points.nagashio`<br>`config:letsgofishing.comparison.scoring.tide-phase-points.wakashio` |  |  |
| 根拠 | `ScoreBasis` | 概念 | 参考スコアの内訳。採点項目ごとに、項目名・判定に使った値・加点または減点の点数・判定の説明（例「向かい風 6.2 m/s（磯）」）を持つ。セルには加点が最も大きい項目と減点が最も大きい項目の名前を出し、詳細にはすべての項目を出す。値が欠けた項目はデータなしと出し、遠方警告の対象の釣り場の波高には予報地点が遠いことを併記する | 内部 | `java:com.letsgofishing.comparison.ScoreBasis`<br>`java:com.letsgofishing.comparison.ReferenceScore.Scored#bases` |  |  |
| 範囲に収める | `clamped` | 概念 | 基準点と加点・減点の合計が 0 未満なら 0、100 を超えれば 100 にすること。詳細では、各項目の点数と基準点の合計を範囲に収める前の値と一致させて出し、収めた場合はそのことを示す | 内部 | `java:com.letsgofishing.comparison.ReferenceScore.Scored#clamped` |  |  |
| 設定ファイル | なし（コードに名前を持たない） | 概念 | 運用者が編集できる、比較画面の採点と表示の設定を書いたファイル。採点パラメータと、表示上限、日中の開始・終了の時刻、同時に要求する釣り場数の上限を読み込む。内容が不正（必須項目の欠落、型の誤り、範囲外の値、しきい値の順序の誤り）ならアプリケーションの起動時にエラーとし、不正な項目名を示す。変更はアプリケーションの再起動で反映する | 運用 |  |  |  |
| 採点パラメータ | `ScoringParameters` | 概念 | 参考スコアの算出に使う設定の総称。基準点、各採点項目のしきい値と点数、種別ごとの重み、向かい風・追い風・横風を判定する角度、風向の採点を行う風速の下限、満潮・干潮と日の出・日の入りの前後の時間、潮回りごとの点数 | 運用 | `java:com.letsgofishing.comparison.domain.ScoringParameters` |  |  |
| 既定の設定 | なし（コードに名前を持たない） | 概念 | 運用者が設定ファイルを用意していないときに使う、アプリケーションに同梱した設定 | 運用 |  |  |  |
| 同時に要求する釣り場数の上限 | `maxConcurrentRequests` | 概念 | 複数の釣り場の条件データを並行して要求するとき、同時に要求する釣り場の数の上限。運用者が設定ファイルで決める。一覧を 1 回表示するごとに、1 つの釣り場につき条件データを 1 回だけ要求する | 運用 | `config:letsgofishing.comparison.display.max-concurrent-requests` |  |  |
| 読み込み中 | なし（コードに名前を持たない） | 概念 | 比較画面を開いたとき、条件データの取得を待たずに画面の枠（日付・時間帯の切り替えを含む）を出し、一覧の位置に出す、一覧を読み込んでいることの表示 | 内部 |  |  |  |
| 再読み込み | なし（コードに名前を持たない） | 概念 | 一覧の読み込みが通信の失敗などで完了しなかったとき、一覧の位置にエラーメッセージと一緒に出す、一覧を読み込み直す操作 | 内部 |  |  |  |
