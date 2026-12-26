package com.letsgofishing.comparison.config;

import com.letsgofishing.comparison.CompareSpotsUseCase;
import com.letsgofishing.comparison.application.CompareSpotsService;
import com.letsgofishing.comparison.application.ConditionsSource;
import com.letsgofishing.comparison.application.SpotSource;
import com.letsgofishing.core.web.NavigationItem;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/// comparison の組み立て。設定（[ComparisonProperties]）を有効にし、ユースケースに渡す採点パラメータと表示の設定に変える
/// （spot-comparison 要件 9.3、design「ファイル構成の計画」）。
///
/// ユースケースの実装は素の Java なので、ここで Bean として生成し、出力 port の実装を結び付ける。出力アダプタ
/// （比較対象の釣り場、条件データ）は自身が Bean になっているので、ここでは出力 port として受け取るだけにする。
/// 時計は core の [Clock] の Bean を使う。共通レイアウトのナビゲーションに「比較」も登録する。
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ComparisonProperties.class)
public class ComparisonConfig {

    // ナビゲーションの並び順。「釣り場」（SpotsConfig の 10）より大きくし、その次に並べる
    private static final int NAVIGATION_ORDER = 20;

    /// 公開 API の入力 port。画面のコントローラが注入する（spot-comparison 要件 11.2 の同時数の上限は表示の設定で渡す）。
    @Bean
    CompareSpotsUseCase compareSpotsUseCase(
            SpotSource spotSource, ConditionsSource conditionsSource, ComparisonProperties properties, Clock clock) {
        return new CompareSpotsService(
                spotSource, conditionsSource, properties.toScoringParameters(), properties.toDisplaySettings(), clock);
    }

    /// 共通レイアウトのナビゲーションの「比較」（spot-comparison 要件 1.5）。core の NavigationRegistry が集め、「釣り場」（順 10）の次に並べる。
    @Bean
    NavigationItem comparisonNavigationItem() {
        return new NavigationItem("比較", "/comparison", NAVIGATION_ORDER);
    }
}
