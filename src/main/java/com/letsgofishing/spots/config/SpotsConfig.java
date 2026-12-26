package com.letsgofishing.spots.config;

import com.letsgofishing.core.web.NavigationItem;
import com.letsgofishing.spots.FindInitialMapExtentUseCase;
import com.letsgofishing.spots.FindSpotsUseCase;
import com.letsgofishing.spots.ManageSpotsUseCase;
import com.letsgofishing.spots.application.FindInitialMapExtentService;
import com.letsgofishing.spots.application.FindSpotsService;
import com.letsgofishing.spots.application.ManageSpotsService;
import com.letsgofishing.spots.application.PrefectureAreaSource;
import com.letsgofishing.spots.application.SpotRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * spots の組み立て。ユースケースの実装は素の Java なので、ここで Bean として生成し、出力 port の実装（出力アダプタ）を結び付ける。
 *
 * <p>出力アダプタ（永続化、境界データ）は自身が Bean になっているので、ここでは {@link SpotRepository} と {@link PrefectureAreaSource} を受け取るだけにする。共通ヘッダーのナビゲーションに「釣り場」も登録する。
 */
@Configuration(proxyBeanMethods = false)
public class SpotsConfig {

    // ナビゲーションの並び順。画面を持つ機能の中で最初に並べる（後続の「比較」は 20）
    private static final int NAVIGATION_ORDER = 10;

    @Bean
    FindSpotsUseCase findSpotsUseCase(SpotRepository repository) {
        return new FindSpotsService(repository);
    }

    @Bean
    ManageSpotsUseCase manageSpotsUseCase(SpotRepository repository) {
        return new ManageSpotsService(repository);
    }

    /** 地図の初期範囲（spot-registry 要件 9.3、9.6）。区域は生成時に 1 回だけ読むので、境界データが読めなければ起動が失敗する。 */
    @Bean
    FindInitialMapExtentUseCase findInitialMapExtentUseCase(PrefectureAreaSource prefectureAreas) {
        return new FindInitialMapExtentService(prefectureAreas);
    }

    /** 共通ヘッダーのナビゲーションの「釣り場」（spot-registry 要件 8.1）。core の NavigationRegistry が集めて並べる。 */
    @Bean
    NavigationItem spotsNavigationItem() {
        return new NavigationItem("釣り場", "/spots", NAVIGATION_ORDER);
    }
}
