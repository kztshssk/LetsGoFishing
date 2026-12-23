package com.letsgofishing.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/// comparison をアプリ全体として組み立てて確かめる（spot-comparison design「結合テスト」）。
///
/// Testcontainers の PostgreSQL 17 で、既定の設定（同梱の `application.yml`）のままアプリのコンテキストを丸ごと起動する。
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ComparisonApplicationIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    // --- 共通レイアウトのナビゲーション（1.5） ---

    @ParameterizedTest
    @ValueSource(strings = {"/spots", "/spots/new", "/comparison"})
    void どの画面の共通ヘッダーにも釣り場の次に比較画面へのリンクを出す(String uri) {
        assertThat(getOk(uri))
                .containsSubsequence(
                        "<header",
                        "<nav",
                        "<a href=\"/spots\">釣り場</a>",
                        "<a href=\"/comparison\">比較</a>",
                        "</nav>",
                        "</header>");
    }

    private String getOk(String uri) {
        MvcTestResult result = mvc.get().uri(uri).exchange();
        assertThat(result).hasStatusOk();
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
