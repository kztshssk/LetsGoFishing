# 比較画面の採点と表示の設定

比較画面（`/comparison`）の参考スコアの採点パラメータと表示の設定を、運用者が変えるための手順。設定の正本は、既定値が `src/main/resources/application.yml` の `letsgofishing.comparison`、検証が `ComparisonProperties`（`com.letsgofishing.comparison.config`）。設計の正本は `.kiro/specs/spot-comparison/design.md`（「config」の ComparisonProperties）。

## 設定ファイルの場所と反映

| 項目 | 内容 |
|---|---|
| 運用者の設定ファイル | `./config/comparison.yml`（アプリを起動したときの作業ディレクトリからの相対パス） |
| 取り込み方 | `application.yml` の `spring.config.import: optional:file:./config/comparison.yml` |
| ファイルがないとき | jar の中の `application.yml` の既定値で起動する |
| ファイルがあるとき | ファイルに書いたキーだけが既定値より優先される。書かなかったキーは既定値のまま |
| 反映の時点 | アプリの再起動。実行中にファイルを変えても、次に起動するまで反映されない |
| リポジトリ | `/config/` は `.gitignore` で追跡から外している。設定ファイルはリポジトリに入れない |

- 設定ファイルを使うのはローカル。本番（ECS）では設定ファイルを置かず、下の「本番での変え方」のとおり環境変数で上書きする（ADR-0025）
- 設定ファイルには `letsgofishing.comparison` から書く。最小の例（基準点だけを変える）:

  ```yaml
  letsgofishing:
    comparison:
      scoring:
        base-score: 60
  ```

## キーと既定値と検証

キーはすべて `letsgofishing.comparison.` の下。どのキーも必須で、既定値は `application.yml` にだけある（`ComparisonProperties` は既定値を持たない）。設定ファイルで値を空にすると、既定値に戻らず欠落として起動に失敗する。

### 表示（`display`）

| キー | 既定値 | 検証 |
|---|---|---|
| `display.max-spots` | `10` | 整数、1 以上 50 以下。表示上限（一覧に出す釣り場数） |
| `display.daytime-start` | `"05:00"` | 時刻（`HH:mm`）。表示範囲「日中」の開始 |
| `display.daytime-end` | `"19:00"` | 時刻（`HH:mm`）。表示範囲「日中」の終了。開始より後。どの表示間隔でも日中に列が 1 つ以上ある |
| `display.max-concurrent-requests` | `3` | 整数、1 以上 10 以下。同時に条件データを要求する釣り場数の上限 |

- `max-concurrent-requests` を上げるときは、conditions の DB 接続の使い方（1 件あたり最大 3）と接続プールの大きさを確かめる

### 採点（`scoring`）

| キー | 既定値 | 検証 |
|---|---|---|
| `scoring.base-score` | `50` | 整数、0 以上 100 以下。基準点 |
| `scoring.wind-speed` | 3 未満 `15`、5 未満 `5`、7 未満 `-5`、10 未満 `-20`、それ以上 `-35` | しきい値の段（下の「しきい値の段の書き方」）。`below` は正で昇順、点数は値とともに増えない。単位は m/s |
| `scoring.wind-direction.head-wind-within-deg` | `45` | 整数、0 以上 180 以下。向かい風とみなす角度 |
| `scoring.wind-direction.tail-wind-within-deg` | `45` | 整数、0 以上 180 以下。追い風とみなす角度。向かい風の角度との合計は 180 以下 |
| `scoring.wind-direction.head-wind-points` | `-10` | 整数、0 以下。向かい風の点数（重みを掛ける前） |
| `scoring.wind-direction.tail-wind-points` | `5` | 整数、0 以上。追い風の点数（重みを掛ける前） |
| `scoring.wind-direction.min-wind-speed-ms` | `3` | 0 以上の有限の数。風向の採点を行う風速（m/s）の下限 |
| `scoring.wind-direction.spot-type-weights.breakwater` | `1.0` | 0 以上の有限の数。堤防の重み |
| `scoring.wind-direction.spot-type-weights.rocky` | `1.5` | 0 以上の有限の数。磯の重み |
| `scoring.wind-direction.spot-type-weights.surf` | `1.5` | 0 以上の有限の数。サーフの重み |
| `scoring.wave-height.breakwater` | 0.5 未満 `10`、1.0 未満 `5`、1.5 未満 `-5`、2.5 未満 `-20`、それ以上 `-40` | しきい値の段。`below` は正で昇順。単位は m（有義波高） |
| `scoring.wave-height.rocky` | 0.5 未満 `10`、1.0 未満 `0`、1.5 未満 `-15`、2.0 未満 `-30`、それ以上 `-50` | 同上 |
| `scoring.wave-height.surf` | 0.5 未満 `0`、1.0 未満 `5`、1.5 未満 `0`、2.0 未満 `-15`、それ以上 `-35` | 同上。波高は点数の増減を問わない（サーフは波が少しある方が高い） |
| `scoring.precipitation` | 0.1 未満 `0`、1 未満 `-5`、3 未満 `-15`、それ以上 `-30` | しきい値の段。`below` は正で昇順、点数は値とともに増えない。単位は mm |
| `scoring.moving-tide.window` | `1h` | 期間。0 より長く 6 時間以下。満潮・干潮の時刻より前と後の長さ |
| `scoring.moving-tide.points` | `10` | 整数、0 以上。潮が動く時間帯の加点 |
| `scoring.tide-phase-points.ooshio` | `10` | 整数。大潮の点数 |
| `scoring.tide-phase-points.nakashio` | `5` | 整数。中潮の点数 |
| `scoring.tide-phase-points.koshio` | `-5` | 整数。小潮の点数 |
| `scoring.tide-phase-points.nagashio` | `-10` | 整数。長潮の点数 |
| `scoring.tide-phase-points.wakashio` | `-5` | 整数。若潮の点数 |
| `scoring.mazume.window` | `1h` | 期間。0 より長く 6 時間以下。日の出・日の入りの時刻より前と後の長さ |
| `scoring.mazume.points` | `10` | 整数、0 以上。朝まずめ・夕まずめの加点 |

- 期間（`window`）は `30m`、`1h`、`90m` のように単位を付けて書く。単位のない数はミリ秒として読まれる
- 種別（`breakwater`・`rocky`・`surf`）と潮回り（`ooshio`〜`wakashio`）の値は、すべてそろっている必要がある。1 つでも欠けると起動に失敗する

## しきい値の段の書き方

風速・有義波高（種別ごと）・降水量は、しきい値の段で採点する。値が `below` 未満となる最初の段の `points` が点数になり、どの段にも当たらない（値が最後の `below` 以上の）ときは `points-at-or-above` になる。

```yaml
letsgofishing:
  comparison:
    scoring:
      wind-speed:
        thresholds:
          - { below: 3, points: 15 }   # 3 m/s 未満
          - { below: 5, points: 5 }    # 3 以上 5 未満
          - { below: 7, points: -5 }   # 5 以上 7 未満
          - { below: 10, points: -20 } # 7 以上 10 未満
        points-at-or-above: -35        # 10 以上
```

- 段は 1 段以上。`below` は正の有限の数で、段の順に厳密に増える（同じ値の段を続けない）
- 風速と降水量は、段の順に点数が増えない（`points-at-or-above` は最後の段の点数以下）。有義波高にはこの制約はない
- **リストは丸ごと置き換わる**: 設定ファイルに `thresholds` を書くと、既定値の段とは混ざらず、書いた段だけになる。1 つの段の値だけを変えるときも、その `thresholds` の段をすべて書く。例えば `thresholds` に 2 段だけ書くと、段は 2 段になる
- `points-at-or-above` などリストでないキーは、項目ごとに上書きされる。`thresholds` だけを書けば `points-at-or-above` は既定値のまま

段の 1 つ（風速の 7 m/s 未満の点数を `-10` に）だけを変える例:

```yaml
letsgofishing:
  comparison:
    scoring:
      wind-speed:
        thresholds:
          - { below: 3, points: 15 }
          - { below: 5, points: 5 }
          - { below: 7, points: -10 }
          - { below: 10, points: -20 }
```

## 起動時のエラーの読み方

設定に誤り（必須の項目の欠落、型の誤り、範囲外の値、しきい値の順序の誤り）があると、アプリは起動せず、ERROR のログに `APPLICATION FAILED TO START` と誤りの一覧を出す。`Property:` の行が不正な項目名、`Reason:` の行が理由。

```text
***************************
APPLICATION FAILED TO START
***************************

Description:

Binding to target com.letsgofishing.comparison.config.ComparisonProperties failed:

    Property: letsgofishing.comparison.display.maxSpots
    Value: "0"
    Reason: 1 以上の値にしてください

Action:

Update your application's configuration
```

項目名の形は誤りの種類で変わる。

| 誤りの種類 | 項目名の形 | 例 |
|---|---|---|
| 範囲外・欠落・順序の誤り（検証の誤り） | Java の名前の形（`maxSpots`、`windSpeed`） | `letsgofishing.comparison.scoring.tidePhasePoints.ooshio`、`Value: "null"`、`Reason: null は許可されていません` |
| 型の誤り（数でない値など） | 設定キーの形（`max-spots`） | `Failed to bind properties under 'letsgofishing.comparison.display.max-spots' to java.lang.Integer`。`Origin:` の行に読み込んだファイルと行・列（`Origin: URL [file:config/comparison.yml] - 4:18`） |

- Java の名前の形は、設定キーの `-` の次の文字を大文字にしたもの（`wind-speed` → `windSpeed`、`spot-type-weights` → `spotTypeWeights`）。設定ファイルでは `-` の形で直す
- `Reason:` の言葉は JVM のロケールで変わる（日本語の環境では「1 以上の値にしてください」、英語の環境では `must be greater than or equal to 1`）
- `Value: "null"` は、その項目が設定のどこにもないことを示す。設定ファイルで値を空にした場合や、`thresholds` の段に `below`・`points` の片方を書き忘れた場合に出る

項目どうしの関係の検査は、次の名前で出る（`Reason:` は英語の固定の文）。

| 項目名の末尾 | 理由（`Reason:`） | 直し方 |
|---|---|---|
| `display.daytimeStartBeforeEnd` | `daytime-start must be before daytime-end` | 日中の開始を終了より前にする |
| `display.daytimeSlotForEveryInterval` | `daytime-start and daytime-end must include a time slot for every interval` | 日中に 3 時間の倍数の時（`00:00`・`03:00`・…・`21:00`）を 1 つ以上含める。3 時間ごとの列はその時刻だけなので、含まないと列が 0 個になる |
| `….thresholdsAscending` | `thresholds[].below must be in strictly ascending order` | その段の `below` を昇順にする |
| `….pointsNonIncreasing` | `thresholds[].points and points-at-or-above must not increase` | 風速・降水量の点数を、段の順に増えないようにする |
| `….thresholds[n].belowFinite` | `below must be finite` | `below` に `.inf`・`.nan` を書かない |
| `wind-direction` の `windRelationAnglesTotalAtMost180` | `head-wind-within-deg + tail-wind-within-deg must be 180 or less` | 向かい風と追い風の角度の合計を 180 以下にする |
| `wind-direction` の `minWindSpeedMsFinite` | `min-wind-speed-ms must be finite` | 有限の数にする |
| `spotTypeWeights` の `breakwaterFinite`・`rockyFinite`・`surfFinite` | `… must be finite` | 有限の数にする |

例: 風速の段の `below` だけを `5`、`3` の順に書いた場合（リストが丸ごと置き換わり、書かなかった `points` も欠ける）

```text
    Property: letsgofishing.comparison.scoring.windSpeed.thresholds[0].points
    Value: "null"
    Reason: null は許可されていません

    Property: letsgofishing.comparison.scoring.windSpeed.thresholds[1].points
    Value: "null"
    Reason: null は許可されていません

    Property: letsgofishing.comparison.scoring.windSpeed.thresholdsAscending
    Value: "false"
    Reason: thresholds[].below must be in strictly ascending order
```

## 本番での変え方

本番（ECS）では、タスク定義（CDK）の `environment` に環境変数を書いて既定値を上書きする（ADR-0025）。環境変数は `application.yml` と `./config/comparison.yml` より優先される。

- 変数名は、キーを大文字にし、`.` を `_` にし、`-` を取り除く

  | キー | 環境変数 |
  |---|---|
  | `scoring.base-score` | `LETSGOFISHING_COMPARISON_SCORING_BASESCORE` |
  | `display.max-spots` | `LETSGOFISHING_COMPARISON_DISPLAY_MAXSPOTS` |
  | `scoring.wind-speed.thresholds[0].below` | `LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_0_BELOW` |

- しきい値の段は、添字を `_` で囲んで 1 つの値ずつ書く。**リストは丸ごと置き換わるので、変えない段も含めて段をすべて書く**。書かなかった段は既定値に戻らず消える。たとえば 0 番の段だけを書くと段は 1 段になり、検証を通ってしまうことがある。風速の段をすべて書く例:

  ```
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_0_BELOW=3
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_0_POINTS=15
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_1_BELOW=5
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_1_POINTS=5
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_2_BELOW=7
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_2_POINTS=-5
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_3_BELOW=10
  LETSGOFISHING_COMPARISON_SCORING_WINDSPEED_THRESHOLDS_3_POINTS=-20
  ```

- 反映は CDK のデプロイで行う。新しいタスクが起動したときに反映される（再起動にあたる）。値が不正なら新しいタスクが起動に失敗し、デプロイのサーキットブレーカーで前のバージョンに戻る。原因は CloudWatch Logs の起動時のエラー（下の「起動時のエラーの読み方」と同じ形）で確かめる

## 変えるときの手順

ローカルでの手順。本番は上の「本番での変え方」で、1 の代わりに CDK の環境変数を直し、2 の代わりにデプロイする。

1. `./config/comparison.yml` を作るか開き、変えるキーだけを書く（しきい値の段は、変える `thresholds` の段をすべて書く）
2. アプリを再起動する
3. 起動に失敗したら、上の「起動時のエラーの読み方」で項目を直して、もう一度起動する
4. 比較画面のセルの詳細で、項目ごとの根拠と点数が変わったことを確かめる

既定値そのものを変えるとき（全環境の既定を変える）は、`application.yml` を直し、このページの表と `ComparisonPropertiesTest` の既定値の一覧も同じ変更で直す。
