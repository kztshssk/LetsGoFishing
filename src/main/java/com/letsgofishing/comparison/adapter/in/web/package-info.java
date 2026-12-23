/// comparison の Web アダプタ。比較画面の枠と一覧の部分 HTML を Spring MVC と Thymeleaf で返し、入力 port を呼ぶだけでビジネス判断を持たない。
///
/// 釣り場を変える操作（登録・編集・削除・比較対象の切り替え）は持たない（spot-comparison 要件 1.6）。
@PrimaryAdapter
package com.letsgofishing.comparison.adapter.in.web;

import org.jmolecules.architecture.hexagonal.PrimaryAdapter;
