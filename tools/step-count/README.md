# ステップ数を数えるスクリプト

`step-count.sh` は、ステップ数（論理行。空行とコメントだけの行を除いた行）を cloc で数え、git の履歴から計算し直す。結果は保存せず、閾値で失敗にもしない。判断の理由は [ADR-0031](../../docs/adr/0031-step-count-with-cloc.md)、サブコマンドと出力の読み方は [`docs/operations/step-count.md`](../../docs/operations/step-count.md)。

```bash
tools/step-count/step-count.sh snapshot [ref]              # ref の時点の総ステップ数（省略時は HEAD）
tools/step-count/step-count.sh pr <番号>                   # PR の新規・修正・削除のステップ数
tools/step-count/step-count.sh report <開始日> <終了日>    # 期間の不具合の密度とテストの比率
```

## 前提

- bash（Windows では Git Bash）、git、perl、curl、tar、sha256sum。Git Bash と GitHub Actions の ubuntu にはどれも入っている
- `pr` と `report` は gh（ログイン済み）。CI の `pr` は gh を使わず、GitHub Actions のイベントの内容を読む

## cloc の入手

| 項目 | 内容 |
|---|---|
| 入手元 | https://github.com/AlDanial/cloc/releases |
| 版 | 2.12（`cloc-2.12.pl`） |
| SHA-256 | `621592d34f835ef178115a1643f15ebc8e73ec1d47b5484c46376fc15b78f03e`（Releases の digest と同じ） |

版とハッシュの正本は `step-count.sh` の `CLOC_VERSION` と `CLOC_SHA256`。実行のたびに一時ディレクトリへ取得し、ハッシュが一致しなければ止まる。リポジトリには同梱しない。

版を上げるときは、Releases の新しい版の `cloc-<版>.pl` の digest（`gh api repos/AlDanial/cloc/releases --jq '.[0].assets[] | .name + " " + .digest'`）を確かめ、`step-count.sh` の 2 つの定数とこの表を直す。cloc の版が変わると数え方が変わりうるので、比べられるのは同じ版で数えた結果どうしだけになる。

## 数える範囲

ADR-0031 のとおり。スクリプトでは次のように決める。

- 対象は `src/main`（本番）と `src/test`・`src/e2eTest`（テスト）の、拡張子が `java`・`html`・`js`・`css`・`sql` のファイル。ほか（設定、データ、`build/`、WebJars、`*.gradle.kts`）は対象のディレクトリや拡張子に入らないので数えない
- 言語は拡張子で決める（`html` は Thymeleaf のテンプレートを含めて HTML）
- 領域は、Java はパッケージの最上位（`com.letsgofishing.<領域>`）、ほかはパスに最初に現れる領域の名前のディレクトリ（例: `templates/spots/`、`static/js/core/`）。どれにも当たらないもの（`LetsGoFishingApplication.java`、マイグレーション、`app.css`、アーキテクチャのテストなど）は「領域なし」にする
- 中身が同じファイルも 1 つずつ数える（cloc の `--skip-uniqueness`）
