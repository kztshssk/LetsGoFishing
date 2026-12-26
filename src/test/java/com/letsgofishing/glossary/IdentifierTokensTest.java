package com.letsgofishing.glossary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

/** 識別子を単語に分ける部品（{@link IdentifierTokens}）を確かめる（ubiquitous-language 要件 3.1、3.2）。 */
class IdentifierTokensTest {

    @Test
    void camelCaseを大文字の境目で分ける() {
        assertThat(IdentifierTokens.split("isFresh")).containsExactly("is", "fresh");
        assertThat(IdentifierTokens.split("TideNotPublishedTtl")).containsExactly("tide", "not", "published", "ttl");
    }

    @Test
    void snake_caseをアンダースコアで分ける() {
        assertThat(IdentifierTokens.split("retry_not_before")).containsExactly("retry", "not", "before");
    }

    @Test
    void kebab_caseをハイフンで分ける() {
        assertThat(IdentifierTokens.split("tide-not-published-ttl")).containsExactly("tide", "not", "published", "ttl");
    }

    @Test
    void ドット区切りと空白でも分ける() {
        assertThat(IdentifierTokens.split("letsgofishing.conditions.tide-not-published-ttl"))
                .containsExactly("letsgofishing", "conditions", "tide", "not", "published", "ttl");
        assertThat(IdentifierTokens.split("forecast cache")).containsExactly("forecast", "cache");
    }

    @Test
    void 大文字の連なりは次の単語の頭文字の前で切る() {
        assertThat(IdentifierTokens.split("URLParser")).containsExactly("url", "parser");
        assertThat(IdentifierTokens.split("parseURL")).containsExactly("parse", "url");
    }

    @Test
    void 大文字だけの列挙値は区切り文字だけで分ける() {
        assertThat(IdentifierTokens.split("OOSHIO")).containsExactly("ooshio");
        assertThat(IdentifierTokens.split("NOT_PUBLISHED")).containsExactly("not", "published");
    }

    @Test
    void 区切りが続いても空の単語を作らない() {
        assertThat(IdentifierTokens.split("__a--b..c  ")).containsExactly("a", "b", "c");
        assertThat(IdentifierTokens.split("")).isEmpty();
    }

    @Test
    void 単語の列が連続して含まれるときだけ一致とする() {
        List<String> haystack = IdentifierTokens.split("retryNotBefore");

        assertThat(IdentifierTokens.containsSequence(haystack, List.of("not", "before")))
                .isTrue();
        assertThat(IdentifierTokens.containsSequence(haystack, List.of("retry", "not", "before")))
                .isTrue();
        assertThat(IdentifierTokens.containsSequence(haystack, List.of("retry", "before")))
                .isFalse();
        assertThat(IdentifierTokens.containsSequence(haystack, List.of("before", "not")))
                .isFalse();
        assertThat(IdentifierTokens.containsSequence(List.of("not"), List.of("not", "before")))
                .isFalse();
    }

    @Test
    void 部分文字列では一致としない() {
        assertThat(IdentifierTokens.containsSequence(IdentifierTokens.split("staleness"), List.of("stale")))
                .isFalse();
        assertThat(IdentifierTokens.containsSequence(IdentifierTokens.split("isStale"), List.of("stale")))
                .isTrue();
    }

    @Test
    void 空の単語の列は照合できない() {
        assertThatThrownBy(() -> IdentifierTokens.containsSequence(List.of("a"), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
