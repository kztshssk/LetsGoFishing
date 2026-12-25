package com.letsgofishing.spots.adapter.in.web;

import com.letsgofishing.spots.FindInitialMapExtentUseCase;
import com.letsgofishing.spots.MapExtent;
import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/// 現在地を受けて、地図の初期範囲（現在地の都道府県の区域の全体が収まる範囲）を返す（spot-registry 要件 9.3、9.6、9.9。design
/// 「InitialMapExtentController と CurrentLocationForm」）。
///
/// - 区域が決まれば 200 と範囲の4つの値の JSON（`south`、`west`、`north`、`east`）、決まらなければ 204
/// - 現在地は要求の本文（フォーム）で受け、URL に入れさせないため GET は受けない（405）。200・204・400 の応答には `Cache-Control: no-store` を付ける
/// - 値がない・数でない・地球上の範囲の外は 400 で、本文を返さない
///
/// **入力の誤りをここで 400 にする理由**: Spring の既定の処理（`MethodArgumentNotValidException` → `DefaultHandlerExceptionResolver`）は、拒否した値
/// を含む例外を WARN で記録する。現在地をログに残さない（spot-registry 要件 9.9）ため、検証の結果をここで受けて、項目の名前と誤りの種類だけを
/// DEBUG で出す。型の不一致も検証の結果に入るので、core の共通のハンドラに届かず 500 にもならない。
@Controller
class InitialMapExtentController {

    private static final Logger log = LoggerFactory.getLogger(InitialMapExtentController.class);

    static final String PATH = "/spots/initial-map-extent";

    private final FindInitialMapExtentUseCase findInitialMapExtent;

    InitialMapExtentController(FindInitialMapExtentUseCase findInitialMapExtent) {
        this.findInitialMapExtent = findInitialMapExtent;
    }

    @PostMapping(path = PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<MapExtent> find(
            @Valid @ModelAttribute CurrentLocationForm currentLocation, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            // 拒否した値（現在地）は出さない
            List<String> problems = bindingResult.getFieldErrors().stream()
                    .map(error -> error.getField() + ":" + error.getCode())
                    .toList();
            log.debug("Current location is not valid: {}", problems);
            return ResponseEntity.badRequest()
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        return findInitialMapExtent
                .findInitialMapExtent(currentLocation.toCoordinates())
                .map(extent ->
                        ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(extent))
                .orElseGet(() -> ResponseEntity.noContent()
                        .cacheControl(CacheControl.noStore())
                        .build());
    }
}
