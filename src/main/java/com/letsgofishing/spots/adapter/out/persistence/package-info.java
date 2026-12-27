/// 釣り場の永続化アダプタ。`spot` テーブルを JPA で読み書きし、出力 port `SpotRepository` を実装する。
@SecondaryAdapter
package com.letsgofishing.spots.adapter.out.persistence;

import org.jmolecules.architecture.hexagonal.SecondaryAdapter;
