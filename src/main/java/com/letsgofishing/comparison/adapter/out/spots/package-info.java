/// comparison の、spots を呼ぶ出力アダプタ。spots の公開 API（名前付きインターフェース `query`）の結果を comparison の写しに変える。
///
/// spots の型を参照してよいのはこのパッケージだけ（spot-comparison design「許可する依存」）。
///
/// 修飾なしの `@Adapter` にする。spots の入力 port（`@PrimaryPort`）を呼ぶため、jMolecules の Secondary adapter の規則（Secondary port
/// だけを参照できる）に当たらないようにする。
@Adapter
package com.letsgofishing.comparison.adapter.out.spots;

import org.jmolecules.architecture.hexagonal.Adapter;
