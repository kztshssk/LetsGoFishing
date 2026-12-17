# 用語集（ユビキタス言語）

業務の概念ごとに、日本語の用語（正）・英語名・定義を、境界づけられたコンテキストごとに決めた一覧です（ADR-0019）。

> この文書は生成物です。手で直さず、正本の `<コンテキスト>.yaml` を直して `./gradlew generateGlossaryDocs` を実行してください。

## 使い方

- 正本はコンテキストごとの YAML（`<コンテキスト>.yaml`）で、形は `schema.json` が定めます。AI は YAML を読みます
- 用語の日本語は requirements のフェーズで、英語名とコード上の場所は design のフェーズで YAML に書き足します
- 命名の規約（訳し方、改名の規則、DB の命名規則）は `.kiro/steering/naming.md` にあります
- YAML を変えたら `./gradlew generateGlossaryDocs` で文書を生成し直し、YAML と一緒に commit します

## コンテキスト

用語集のファイルはまだありません。
