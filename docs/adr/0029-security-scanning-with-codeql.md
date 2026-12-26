# ADR-0029: セキュリティの静的解析に CodeQL を使い、GitHub Actions で PR ごとに動かす

- **ステータス**: 採用
- **日付**: 2026-12-26
- **関係する steering**: `.kiro/steering/tech.md` の「コード品質」、`.kiro/steering/deployment.md` の「CI/CD の流れ」

## 背景

コードの機械チェックは、フォーマット（Spotless）、Javadoc の誤り（doclint、ADR-0021）、バグになりやすい書き方と null の扱い（Error Prone・NullAway・`-Xlint`、ADR-0024）、アーキテクチャの規約（ArchUnit、Spring Modulith）、テストになっている。ADR-0024 では SpotBugs を「見つかるものの多くが Error Prone と重なる」として採用しなかった。

これらはどれも、1 つの式やメソッドの中の書き方を見る検査で、**外から入った値が危ない使い方に届くか**（汚染の追跡）は見ていない。このアプリには次の入口と出口がある。

- 入口: 認証の無い公開の画面とフォーム（ADR-0015）、現在地の POST（ADR-0027）、釣り場の登録の入力
- 出口: Thymeleaf での HTML の出力（XSS）、JPA と Flyway での SQL（SQL インジェクション）、Open-Meteo と気象庁への HTTP の問い合わせ（SSRF、URL の組み立て）、ログへの出力（ログの偽装）

汚染の追跡でセキュリティの誤りを探す道具として、CodeQL と、SpotBugs のプラグインの Find Security Bugs を比べる。

このプロジェクトは基幹システムへ cc-sdd を適用する前の予習を兼ねており、基幹の規模でも維持できる検査を選ぶ（#27）。

- リポジトリは公開（`kztshssk/LetsGoFishing`）で、CI は GitHub Actions（`.github/workflows/build.yml`）
- JDK は 25。ビルドは Gradle

## 決定

- **CodeQL を GitHub Actions の advanced setup（ワークフローをリポジトリに置く形）で動かす**。default setup（リポジトリの設定画面で有効にする形）は使わない。設定をコードで管理し、アクションを SHA で固定するため（deployment.md「再現性」）
- 対象の言語は `java-kotlin` と `actions`（`.github/workflows` のワークフローも検査する）
- Java は `build-mode: none`（ビルドせずにソースから解析する）にする。コード生成が無く、依存はすべて Maven Central から取れるため
- クエリは `default` のスイートにする。`security-extended` は誤検知が増えるので、まずは入れない
- 動かすのは、PR、master への push、週 1 回の定期実行。定期実行は、CodeQL のクエリが増えたときに既にあるコードを検査し直すため
- 結果は GitHub の Code Scanning のアラートとして PR に出す。**重要度が high 以上のセキュリティのアラートが出た PR はマージできないよう、ルールセットで止める**
  - master を対象にしたルールセットに `code_scanning` のルールを置き、必須の道具を CodeQL、Security alerts を「High or higher」、Alerts（品質の指摘）を「None」にする
  - このルールは、CodeQL の解析が終わっていない PR や、CodeQL が動いていない PR のマージも止める
  - 決めた時点で、リポジトリにはルールセットもブランチ保護も無い（`build.yml` が落ちてもマージできる）。このルールセットが最初のマージの制限になる
- 誤検知は、Code Scanning の画面で理由を付けて却下する。ソースに抑止の注釈は書かない
- `build.yml` には足さず、別のワークフロー（`.github/workflows/codeql.yml`）にする。ビルドとテストの結果を待たずに並行して動かすため

## 検討した選択肢

### 道具

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| CodeQL（採用） | メソッドやクラスをまたいで汚染を追跡する。Spring MVC・JPA・Jackson を組み込みで理解する。公開リポジトリでは無料。結果が PR の差分の行に出る。ワークフロー（`actions`）も検査できる。Java 25 に対応している | 非公開のリポジトリでは GitHub Code Security（有償）が要る。GitHub の外では CLI のライセンスに制約がある。手元では動かさず、結果は CI を待つ | 採用 |
| SpotBugs + Find Security Bugs | Gradle のタスクとして手元でも CI でも同じに動く。GitHub に依存しない。無料で、非公開のコードにも使える。セキュリティの分類だけに絞れる | バイトコードの解析で、汚染の追跡は CodeQL より浅い。Gradle の手順は FindBugs の時代のもので、SpotBugs の Gradle プラグインと組み合わせて自分で設定する。ADR-0024 で別タスクの遅さを理由に SpotBugs を退けた | 不採用: 公開リポジトリでは CodeQL のほうが深く、追加の費用も無い |
| 両方を入れる | 見逃しが減る | 指摘が重なり、2 か所で誤検知を管理する | 不採用: 規模に見合わない |
| 入れない（今のまま） | 手間が無い | 外から入った値の扱いの誤りを機械で見つける手段が無い | 不採用 |

### Java の解析の仕方（build-mode）

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| `none`（採用） | ビルドしないので速く、設定が要らない。Error Prone のコンパイルと切り離せる | コード生成や取れない依存があると、アラートを見逃すことがある | 採用: このプロジェクトには当てはまらない |
| `manual`（`./gradlew classes` などを指定） | 最も正確 | ビルドの手順をワークフローに書く。Error Prone を含むコンパイルの時間がかかる | 不採用: `none` で足りないと分かったら切り替える |
| `autobuild` | 設定が要らない | ビルドの推測に失敗することがある。成功しても結果は `manual` と同じ | 不採用 |

## 結果

### 良い点

- 外から入った値が SQL・HTML・HTTP の問い合わせ・ログに届く経路を、PR ごとに機械で見つけられる
- ワークフローの誤り（`pull_request_target` の危ない使い方など）も検査できる
- 既存のビルドとは別のワークフローなので、ビルドの時間は変わらない

### 受け入れたトレードオフ

- 手元では動かさないので、アラートは PR を出してから分かる
- 誤検知の却下は GitHub の画面に残り、リポジトリのファイルには残らない
- GitHub と公開リポジトリであることに依存する。基幹システムが GitHub の外や非公開のリポジトリにあるなら、この判断はそのまま持ち込めない（見直す条件を参照）

## 見直す条件

- 基幹システムの静的解析の規約や、使えるリポジトリと CI が分かったとき。CodeQL を使えないなら、Find Security Bugs を手元と CI で同じに動かす形を予習し直す
- リポジトリを非公開にするとき（GitHub Code Security の費用がかかる）
- 誤検知の却下が増え、アラートが読まれなくなったとき
- `build-mode: none` で見逃しが分かったとき（`manual` に切り替える）
- `default` のスイートで足りないと分かったとき（`security-extended` を足す）

## 関連

- ADR-0024（コンパイル時の静的解析。SpotBugs を退けた判断）、ADR-0015（認証を設けない）、ADR-0027（現在地をサーバーに送る）
- `.kiro/steering/tech.md`「コード品質」、`.kiro/steering/deployment.md`「CI/CD の流れ」「再現性」
- [CodeQL](https://codeql.github.com/)、[CodeQL Action](https://github.com/github/codeql-action)、[Find Security Bugs](https://find-sec-bugs.github.io/)
