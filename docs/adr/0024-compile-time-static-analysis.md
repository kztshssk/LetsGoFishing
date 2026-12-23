# ADR-0024: コンパイルで Error Prone・NullAway・-Xlint を動かし、指摘でビルドを落とす

- **ステータス**: 採用
- **日付**: 2026-12-21
- **関係する steering**: `.kiro/steering/tech.md` の「コード品質」、`.kiro/steering/coding-style.md` の「検査」

## 背景

コードの機械チェックは、フォーマット（Spotless）、Javadoc の誤り（doclint、ADR-0021）、アーキテクチャの規約（ArchUnit、Spring Modulith）、用語集の照合（ADR-0019）、テストだった。バグになりやすい書き方と null の扱いを検査するものは無く、javac の `-Xlint` も指定していなかった。

tech.md は欠損値を `null` で表し、JSpecify の `@Nullable` で明示すると決めている。注釈は本番のコードの 60 ファイル・214 か所にあったが、注釈とコードが合っているかは誰も確かめていなかった。`@NullMarked` は 0 件で、「注釈の無い型は null にならない」という約束は暗黙だった。

このプロジェクトは基幹システムへ cc-sdd を適用する前の予習を兼ねており、基幹の規模でも維持できる検査を選ぶ（#27）。

## 決定

- **Error Prone を javac に組み込み、本番・テスト・E2E のすべてのコードで既定のチェックを動かす**。既定で WARNING のチェックも、`-Werror` でビルドを落とす
- **NullAway を本番のコードだけで ERROR にする**。`AnnotatedPackages=com.letsgofishing` で、注釈の無い型を null にならないとみなす。`@NullMarked` は付けない
- **javac の `-Xlint:all` を有効にし、`serial` と `classfile` だけを外す**
  - `serial`: 例外クラスを Java の直列化で送り受けしないので、`serialVersionUID` は意味を持たない
  - `classfile`: 依存のライブラリのクラスファイルの問題（commons-suncalc が参照する SpotBugs の注釈がクラスパスに無い）で、自分のコードでは直せない
- **テストのコードでは Error Prone の `UnicodeInCode` を外す**。テストメソッドの名前を日本語で書く（ADR-0021）ため。本番のコードでは残す
- **個別の抑止は `@SuppressWarnings("<チェック名>")` を最も狭い範囲に付け、理由をコメントに書く**
- 版は `build.gradle.kts` を正本とする（導入時は Error Prone 2.54.0、NullAway 0.14.4、Gradle プラグイン `net.ltgt.errorprone` 5.2.0）

導入時に見つかった指摘のうち、上で外したものを除く 19 件（本番 13 件、テスト 6 件）はすべて振る舞いを変えずに直すか、理由を書いて抑止した。実行時に NullPointerException になる経路は見つからなかった。

## 検討した選択肢

### 道具

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| Error Prone + NullAway（採用） | javac の中で動き、doclint と同じ場所でビルドが落ちる。誤検知が少ない。JSpecify の注釈をそのまま検査に使える | Error Prone の版を JDK の版に合わせて上げる必要がある | 採用 |
| Checkstyle | 命名や構造の規約を書ける | 書式は Spotless、構造は ArchUnit で守っており、重なる | 不採用 |
| PMD | 検査の種類が多い | Error Prone と重なり、誤検知の調整に手間がかかる | 不採用 |
| SpotBugs | バイトコードを見るので、ライブラリの使い方の誤りも見つかる | 別のタスクで遅い。見つかるものの多くが Error Prone と重なる | 不採用 |

### null を検査する範囲の決め方

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| ビルドの設定でパッケージを指定する（`AnnotatedPackages`、採用） | 注釈を足さずに今の約束（注釈が無ければ null にならない）をそのまま検査できる。新しいモジュールも自動で対象になる | 範囲がソースからは見えない | 採用 |
| `package-info.java` に `@NullMarked` を付ける（`OnlyNullMarked`） | 範囲がソースに書かれ、JSpecify の標準に沿う | すべてのパッケージに付ける必要があり、付け忘れると検査から漏れる | 不採用: 付け忘れを検査する仕組みが別に要る |

### NullAway をテストのコードにも効かせるか

| 選択肢 | 良い点 | 悪い点 | 判断 |
|---|---|---|---|
| 本番のコードだけ（採用） | テストでわざと null を渡す書き方を妨げない | テストの中の null の誤りは実行して初めて分かる | 採用 |
| テストのコードにも効かせる | テストも同じ基準になる | null を渡して失敗を確かめるテストに抑止が増える | 不採用 |

## 結果

### 良い点

- `@Nullable` の付け忘れと、null になりうる値をそのまま使う誤りがコンパイルで見つかる
- 検査はすべて javac の中で動くので、CI にステップを足さずに済み、手元のビルドでも同じ結果になる
- 基幹システムにも「注釈が無ければ null にならない、を機械で守らせる」という型を持ち込める

### 受け入れたトレードオフ

- コンパイルが遅くなる（Error Prone の解析の分）
- Error Prone の WARNING も `-Werror` で落ちるので、版を上げたときに新しいチェックの指摘で落ちることがある
- 抑止の理由はコメントに頼り、機械では確かめない

## 見直す条件

- JDK を上げたときに Error Prone が対応していない、または版を上げるたびに指摘の対応が重いとき
- 抑止が増え、検査が形だけになっていると分かったとき
- JSpecify の `@NullMarked` を前提にするライブラリや道具に合わせる必要が出たとき（`OnlyNullMarked` に切り替える）
- 基幹システムの静的解析の規約が分かったとき

## 関連

- ADR-0021（doclint をコンパイルで動かす判断、テストメソッドの名前を日本語にする判断）
- `.kiro/steering/tech.md`「型と null の扱い」「コード品質」、`.kiro/steering/coding-style.md`「検査」
- [Error Prone](https://errorprone.info/)、[NullAway](https://github.com/uber/NullAway)
