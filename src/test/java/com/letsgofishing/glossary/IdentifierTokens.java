package com.letsgofishing.glossary;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 識別子を単語の列に分け、単語の列どうしで照合する（ubiquitous-language 要件 3.1、3.2）。
 *
 * <ul>
 *   <li>{@code -}・{@code _}・{@code .}・空白で分け、さらに大文字の境目（camelCase）で分ける。単語は小文字にする
 *   <li>大文字の連なりは、次の単語の頭文字の前で切る（{@code URLParser} → {@code url, parser}）。大文字だけの列挙値は区切り文字でだけ分かれる（{@code OOSHIO} → {@code ooshio}）
 *   <li>照合は単語の単位で行い、部分文字列では一致としない（{@code stale} は {@code staleness} に一致しない）
 * </ul>
 */
final class IdentifierTokens {

    /** 区切り文字。続いていても 1 つの区切りとみなす。 */
    private static final Pattern SEPARATORS = Pattern.compile("[-_.\\s]+");

    /** 小文字・数字の後の大文字の前と、大文字の連なりの中で「大文字＋小文字」が始まる前。 */
    private static final Pattern CASE_BOUNDARY = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");

    private IdentifierTokens() {}

    /** 識別子を小文字の単語の列に分ける。空の単語は含めない。 */
    static List<String> split(String identifier) {
        List<String> words = new ArrayList<>();
        for (String part : SEPARATORS.split(identifier, -1)) {
            for (String word : CASE_BOUNDARY.split(part, -1)) {
                if (!word.isEmpty()) {
                    words.add(word.toLowerCase(Locale.ROOT));
                }
            }
        }
        return List.copyOf(words);
    }

    /**
     * {@code haystack} が {@code needle} の単語の列を、同じ順で連続して含むかを判定する。
     *
     * @throws IllegalArgumentException {@code needle} が空のとき（どこにでも一致してしまうため）
     */
    static boolean containsSequence(List<String> haystack, List<String> needle) {
        if (needle.isEmpty()) {
            throw new IllegalArgumentException("照合する単語の列が空です");
        }
        return Collections.indexOfSubList(haystack, needle) >= 0;
    }
}
