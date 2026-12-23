package com.letsgofishing.comparison;

import org.jmolecules.architecture.hexagonal.PrimaryPort;

/// 釣り場の比較の入力 port。自分の Web アダプタに、URL の選択の解釈と比較一覧を提供する（spot-comparison design「CompareSpotsUseCase」）。
///
/// 結果は不変の `record` と変更できない `List` で返す。
@PrimaryPort
public interface CompareSpotsUseCase {

    /// URL の選択を解釈する。比較できる日付の外の日付、読めない値・未知の値は既定値に置き換え、その項目を
    /// [Selection#invalidFields()] に入れる（spot-comparison 要件 2.1、2.2、2.8、2.9）。
    ///
    /// 上流を呼ばず、例外を投げない。項目の指定がない（`null`・空）ときも既定値にするが、無効だった項目には入れない。
    Selection resolveSelection(SelectionInput input);

    /// 比較対象の釣り場ごとに条件データを 1 回ずつ要求し、選択の日付・時間帯で一覧を組み立てる
    /// （spot-comparison 要件 1、3〜8、10.1、11.2、11.3）。
    ///
    /// 比較対象は名前順のまま表示上限までに絞る。1 釣り場の条件データを取得できなくても例外にせず、その行を
    /// [SpotRow.Unavailable] にする。比較対象の読み取りの失敗（DB の接続断など）は想定外として例外のまま上げる。
    ComparisonTable compare(Selection selection);
}
