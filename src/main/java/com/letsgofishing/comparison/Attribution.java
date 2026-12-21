package com.letsgofishing.comparison;

import java.net.URI;
import org.jspecify.annotations.Nullable;

/// 出典の写し。比較一覧の下に出す、データの出典の表示文・リンク・ライセンス（spot-comparison 要件 10.1）。上流から写すのは
/// `adapter/out/conditions` だけ。すべての値が同じ出典は同じ出典とみなす。
///
/// @param text 表示する出典の文
/// @param link 出典のリンク
/// @param license ライセンス。なければ null
public record Attribution(String text, URI link, @Nullable String license) {}
