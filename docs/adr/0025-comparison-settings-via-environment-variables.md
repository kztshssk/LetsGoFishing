# ADR-0025: 本番では比較画面の設定を環境変数で上書きする

- **ステータス**: 採用（実装前）
- **日付**: 2026-12-24
- **関係する steering**: `.kiro/steering/deployment.md` の「設定と秘密情報」

## 背景

比較画面の採点と表示の設定（`letsgofishing.comparison.*`、spot-comparison 要件 9.1〜9.5）は、既定値を `application.yml` に置き、運用者が `./config/comparison.yml` で上書きする形で作った。ローカルではこれで足りるが、本番（ECS on Fargate）でこのファイルをどう渡すかは決めていなかった（#29）。

- deployment.md は「設定は環境変数で渡す」と決めている
- インフラ（CDK）はまだ書いていない。タスク定義の `environment` で環境変数を渡すことはできる
- 設定には、しきい値の段のようなリストがある。Spring Boot はリストを丸ごと置き換え、既定値と混ぜない
- 設定の反映は再起動でよい（要件 9.5）

## 決定

- **本番では、ECS のタスク定義（CDK）の `environment` に環境変数を書き、`application.yml` の既定値を上書きする**。設定ファイル `./config/comparison.yml` は本番では使わない（ローカルで使う）
- 変数名は Spring Boot の環境変数の対応に従う。キーを大文字にし、`.` を `_` にし、`-` を取り除く（例: `letsgofishing.comparison.scoring.base-score` は `LETSGOFISHING_COMPARISON_SCORING_BASESCORE`）
- リストの要素は添字を `_` で囲む（例: `..._WINDSPEED_THRESHOLDS_0_BELOW`）。1 つの段だけを変えるときも、そのリストの段をすべて書く
- 値を変えるときは、CDK を直してデプロイする。新しいタスクの起動が再起動にあたる

## 検討した選択肢

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| 環境変数で上書きする（採用） | deployment.md の約束と一致する。AWS の資源も依存も増えない。変更が CDK のコードに残り、レビューを通る | リストを添字付きの変数で書くので長くなる。書かなかった段は黙って消える | 採用 |
| 設定ファイルをイメージに入れる | YAML のまま書ける | 値を変えるたびにイメージを作り直す。イメージに環境ごとの設定を入れることになり、deployment.md と食い違う | 不採用: deployment.md の約束と食い違う |
| SSM Parameter Store から読む（Spring Cloud AWS） | デプロイせずに値を変えられる | 依存と IAM の権限が増える。反映には結局再起動が要る（要件 9.5）。変更がレビューを通らない | 不採用: 再起動が要るので利点が小さく、仕組みだけが増える |

## 結果

### 良い点

- 本番の設定がすべて CDK のコードにあり、変更が PR のレビューと `cdk diff` を通る
- アプリのコードは変えない（Spring Boot の外部設定の仕組みだけで済む）

### 受け入れたトレードオフ

- しきい値の段を添字付きの変数で書くと、書かなかった段は既定値に戻らず消える。段が減っても検証を通ることがある（例: 風速の段を 0 番だけ書くと 1 段になる）。運用の文書に、リストは段をすべて書くことを明記して補う
- 値を変えるたびにデプロイが要る

## 見直す条件

- 設定を変える頻度が上がり、デプロイの手間が問題になったとき（Parameter Store などを見直す）
- 本番の設定がリストを中心に大きくなり、環境変数で書くのがつらくなったとき（`SPRING_APPLICATION_JSON` でまとめて渡すか、設定ファイルを渡す方法を見直す）

## 関連

- spot-comparison の要件 9.1〜9.5、design「ComparisonProperties」
- `docs/operations/comparison-settings.md`
- ADR-0010（ECS on Fargate）、ADR-0014（検証環境を置かない）
