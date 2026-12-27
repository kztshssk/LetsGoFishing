# コーディング規約

[目的: Java のコードを、外部の規約を土台にして同じ基準で書く。Javadoc には役割・約束・理由を書き、実装の言い換えを書かない]

> Java のコードを書く・直すときだけ読む（既定の steering ではない）。
> 判断の理由・比較した案・見直す条件は ADR を正本とする（[ADR-0021](../../docs/adr/0021-google-java-style-with-deviations.md)、[ADR-0033](../../docs/adr/0033-requirement-ids-out-of-first-sentence.md)、[ADR-0034](../../docs/adr/0034-all-javadoc-in-markdown.md)、[ADR-0024](../../docs/adr/0024-compile-time-static-analysis.md)、[ADR-0032](../../docs/adr/0032-checkstyle-magic-number-only.md)）。判断を変えるときは、先に ADR を書いてからこのファイルを同期する。

## 土台

- [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html) に従う。このファイルの「違うところ」だけが例外
- プロジェクト固有の規約は次を正とし、ここに写さない
  - 型と null、単位、`record` と `enum`、フォーマットの道具: `tech.md`「開発の基準」
  - 名前の付け方、import、依存の向き、時刻、設定: `structure.md`
  - 業務の語と英語名: `naming.md`（用語集）

## 違うところ

| Google Java Style | このプロジェクト |
|---|---|
| 4 フォーマット（インデント 2、1 行 100 文字） | palantir-java-format（インデント 4、1 行 120 文字）。Spotless に任せ、手で整えない |
| 5.2.3 メソッド名は ASCII の lowerCamelCase | テストメソッドの名前は日本語で、確かめる振る舞いを文で書く（例: `保存期間を過ぎたら取り直して上書きする`）。`@DisplayName` は使わない。本番のコードの識別子は英語 |
| 7 Javadoc（`/** */`、英語、public のメンバーには原則として書く） | 下の「Javadoc」に従う |

## Javadoc

### 書く範囲

- 必ず書く: 型（class・interface・record・enum）、`package-info.java`、enum の値と定数、モジュールの公開 API（パッケージの直下）と port のメソッド
- 書かなくてよい: `@Override` するメソッド（説明は interface の側に書く）、getter と setter、依存を受け取るだけのコンストラクタ
- そのほかのメンバーは、名前と型で伝わらない約束があるときだけ書く
- テストは任意。書くならクラスに 1 行で、何を確かめるかと根拠を書く

### 中身

- 日本語で書く。業務の語は用語集の語を使う
- 最初の 1 文で、その要素が何か・何をするかを言い切る
- 書くのは役割・約束・理由。約束とは、失敗したとき、空や `null` のとき、期間の境目、単位、副作用、リトライの有無
- 実装の言い換え（「〜を取得する」「キーを受け取る」）は書かない
- `@param`・`@return`・`@throws` は説明がいるものだけ書く
- 根拠は、どれを指すかが 1 つに決まる形で書く
  - 要件: `marine-conditions 要件 7.1`（spec 名を付ける）
  - design: `marine-conditions design「潮汐の決め方」`
  - steering: `error-handling.md`
  - ADR: `ADR-0009`
- 最初の 1 文に並ぶ要件 ID が 4 つ以上（範囲の `〜` は 1 つと数える）なら、最初の 1 文に書かず、タグの前の最後の段落に `根拠: marine-conditions 要件 …` の形で書く（ADR-0033）

### 書き方

- Javadoc はすべて Markdown の書き方（`///`、JEP 467）で書く。`/** */` は使わない（ADR-0034）
- `///` の 1 行は 120 文字以内にする（palantir-java-format が長い `///` の行を折り返すと、次の行の `///` が落ちる）
- `///` では、コード上の名前を `` `X` ``、参照を `[X#y()]`、手順を `1.`、場合分けを `-` で書く。段落は空行で分ける

```java
/// 予報の保存と読み出し、失敗の記録の出力 port。種類と保存のキーごとに 1 件を持つ（marine-conditions 要件 7.1、7.7）。
///
/// **DB の失敗は例外にしない**: キャッシュは作り直せるデータなので、DB の失敗で要求全体を失敗させない
/// （error-handling.md、marine-conditions 要件 8.2）。実装は DB の失敗を捕まえて WARN を 1 回出し、
/// 読み出しは「なし」（[Optional#empty()]）、書き込みは何もしない。
public interface ForecastCache {

    /// 気象予報の保存結果と失敗の記録を返す。
    ///
    /// @return 記録がない、または DB の失敗なら空
    Optional<CachedForecast<WeatherSeries>> findWeather(ForecastKey key);
}
```

- 悪い例: `/// 気象予報を検索する。` と `@param key キー` だけを書く（名前の言い換えで、約束がない）
- 既にあるコードの良い例: `ForecastCache`（約束と理由）、`TideTableSource`（手順のリスト）

### 検査

- コンパイルで doclint（`-Xdoclint:all,-missing`、`-Werror`）が動き、書いた Javadoc の誤り（壊れた参照、HTML の誤り、存在しない `@param`）でビルドが落ちる
- 書き忘れは検査しない。上の「書く範囲」に従って人と AI が判断する
- コード上の名前と `<` を含む文字列は `` `X` `` で囲む（囲まない `<` は HTML のタグとして読まれることがある）

## 静的解析

- コンパイルで Error Prone・NullAway・`-Xlint` が動き、指摘でビルドが落ちる（ADR-0024）。指摘は抑止より先に、振る舞いを変えない書き方で直す
- null になりうる型にだけ `@Nullable` を付ける。注釈の無い型は null にならないとみなされる（本番のコード）。null にならないと分かっていて NullAway が追えないときは `requireNonNull` で示し、理由をコメントに書く
- 意味のある数値リテラルは名前のある定数か設定にする（例外: -1, 0, 1, 2）。本番のコードでは Checkstyle の MagicNumber が違反でビルドを落とす（ADR-0032）。定数の名前とコメントで、値の意味と根拠がその場で読めるようにする
- 抑止するときは `@SuppressWarnings("<チェック名>")` を最も狭い範囲（メソッドかフィールド。同じ理由が型のすべての項目に当たるときだけ型）に付け、理由を 1 行のコメントで書く
