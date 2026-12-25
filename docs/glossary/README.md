# 用語集（ユビキタス言語）

業務の概念ごとに、日本語の用語（正）・英語名・定義を、境界づけられたコンテキストごとに決めた一覧です（ADR-0019）。

> この文書は生成物です。手で直さず、正本の `<コンテキスト>.yaml` を直して `./gradlew generateGlossaryDocs` を実行してください。

## 使い方

- 正本はコンテキストごとの YAML（`<コンテキスト>.yaml`）で、形は `schema.json` が定めます。AI は YAML を読みます
- 用語の日本語は requirements のフェーズで、英語名とコード上の場所は design のフェーズで YAML に書き足します
- 命名の規約（訳し方、改名の規則、DB の命名規則）は `.kiro/steering/naming.md` にあります
- YAML を変えたら `./gradlew generateGlossaryDocs` で文書を生成し直し、YAML と一緒に commit します

## コンテキスト

| コンテキスト | 表示名 | モジュール | spec | 用語の数 |
| --- | --- | --- | --- | ---: |
| [comparison](comparison.md) | 釣り場の比較 | `com.letsgofishing.comparison` | spot-comparison | 45 |
| [conditions](conditions.md) | 海の条件 | `com.letsgofishing.conditions` | marine-conditions | 114 |
| [core](core.md) | 共通 | `com.letsgofishing.core` | spot-registry | 9 |
| [spots](spots.md) | 釣り場 | `com.letsgofishing.spots` | spot-registry | 28 |

## spec ごとのコンテキスト

| spec | コンテキスト |
| --- | --- |
| marine-conditions | [conditions](conditions.md) |
| spot-comparison | [comparison](comparison.md) |
| spot-registry | [core](core.md)、[spots](spots.md) |
