package com.letsgofishing.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.core.web.NavigationRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class LetsGoFishingWebPropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(CoreConfig.class);

    @Test
    void トップページの遷移先は既定で釣り場の一覧になる() {
        runner.run(context -> assertThat(
                        context.getBean(LetsGoFishingWebProperties.class).homePath())
                .isEqualTo("/spots"));
    }

    @Test
    void トップページの遷移先を設定で変えられる() {
        runner.withPropertyValues("letsgofishing.web.home-path=/forecast")
                .run(context -> assertThat(context.getBean(LetsGoFishingWebProperties.class)
                                .homePath())
                        .isEqualTo("/forecast"));
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "spots", "//example.com"})
    void スラッシュで始まるアプリ内のパスでなければ起動しない(String homePath) {
        runner.withPropertyValues("letsgofishing.web.home-path=" + homePath)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void ナビゲーションの項目が1つもなくても登録簿を用意する() {
        runner.run(context -> assertThat(context.getBean("navigationRegistry", NavigationRegistry.class)
                        .items())
                .isEmpty());
    }
}
