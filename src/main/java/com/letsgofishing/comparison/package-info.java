/// 釣り場の比較（判断支援）。比較対象の釣り場を、釣り場（行）× 時間帯（列）の一覧に並べ、各セルに参考スコアと根拠を添える。
///
/// 依存してよいのは `core` と、`spots`・`conditions` の名前付きインターフェース `query` だけ（spot-comparison design「許可する依存」）。
/// 上流の型は `adapter/out/spots`・`adapter/out/conditions` の中で、このパッケージの写しに写す。公開 API は自分の Web アダプタだけが使い、
/// 他のモジュールには渡さない（名前付きインターフェースを作らない）。
@ApplicationModule(allowedDependencies = {"core", "spots::query", "conditions::query"})
package com.letsgofishing.comparison;

import org.springframework.modulith.ApplicationModule;
