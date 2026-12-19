package com.letsgofishing.core.web;

import com.letsgofishing.core.config.LetsGoFishingWebProperties;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * トップページ。設定した遷移先（既定は釣り場の一覧）へリダイレクトする。
 *
 * <p>遷移先はパスの設定だけで決め、機能モジュールの型には依存しない。リダイレクトは相対 URL にする（{@code server.tomcat.use-relative-redirects}）。
 */
@Controller
class HomeController {

    private final LetsGoFishingWebProperties properties;

    HomeController(LetsGoFishingWebProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/")
    String home() {
        return "redirect:" + properties.homePath();
    }
}
