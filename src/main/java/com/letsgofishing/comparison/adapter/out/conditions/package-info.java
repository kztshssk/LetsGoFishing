/// comparison の、conditions を呼ぶ出力アダプタ。conditions の公開 API（名前付きインターフェース `query`）の結果を comparison の写しに
/// 変える。
///
/// conditions の型を参照してよいのはこのパッケージだけ（spot-comparison design「許可する依存」）。
///
/// 修飾なしの `@Adapter` にする。conditions の入力 port（`@PrimaryPort`）を呼ぶため、jMolecules の Secondary adapter の規則（Secondary
/// port だけを参照できる）に当たらないようにする。
@Adapter
package com.letsgofishing.comparison.adapter.out.conditions;

import org.jmolecules.architecture.hexagonal.Adapter;
