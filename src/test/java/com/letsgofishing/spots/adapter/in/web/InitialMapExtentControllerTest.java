package com.letsgofishing.spots.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.letsgofishing.core.Coordinates;
import com.letsgofishing.core.config.CoreConfig;
import com.letsgofishing.spots.FindInitialMapExtentUseCase;
import com.letsgofishing.spots.MapExtent;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/// 現在地を受けて地図の範囲を返すエンドポイントの検査（spot-registry 要件 9.3、9.6、9.9。design「InitialMapExtentController と CurrentLocationForm」）。
@WebMvcTest(InitialMapExtentController.class)
@Import(CoreConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class InitialMapExtentControllerTest {

    static final String URI = "/spots/initial-map-extent";

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    FindInitialMapExtentUseCase findInitialMapExtent;

    @Test
    void 区域が決まれば範囲の4つの値をJSONで200で返しキャッシュに残させない() {
        given(findInitialMapExtent.findInitialMapExtent(new Coordinates(35.6895, 139.6917)))
                .willReturn(Optional.of(new MapExtent(35.5, 138.9, 35.9, 139.9)));

        MvcTestResult result = post("35.6895", "139.6917").exchange();

        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(result)
                .bodyJson()
                .isStrictlyEqualTo("{\"south\":35.5,\"west\":138.9,\"north\":35.9,\"east\":139.9}");
    }

    @Test
    void 区域が決まらなければ204で本文なしで返しキャッシュに残させない() {
        given(findInitialMapExtent.findInitialMapExtent(any())).willReturn(Optional.empty());

        MvcTestResult result = post("37.5665", "126.9780").exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(result).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(result).hasBodyTextEqualTo("");
        verify(findInitialMapExtent).findInitialMapExtent(new Coordinates(37.5665, 126.978));
    }

    @Test
    void 日本周辺の外でも地球上の範囲なら検証せずユースケースに任せる() {
        given(findInitialMapExtent.findInitialMapExtent(any())).willReturn(Optional.empty());

        MvcTestResult result = post("-90", "180").exchange();

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        verify(findInitialMapExtent).findInitialMapExtent(new Coordinates(-90, 180));
    }

    @ParameterizedTest(name = "緯度 [{0}] 経度 [{1}]")
    @CsvSource(
            nullValues = "NONE",
            value = {
                "NONE, 139.6917",
                "35.6895, NONE",
                "'', 139.6917",
                "35.6895, ''",
                "35.68x9123, 139.6917",
                "35.6895, 139.69y7123",
                "90.0001234, 139.6917",
                "-90.0001234, 139.6917",
                "35.6895, 180.0001234",
                "35.6895, -180.0001234",
                "NaN, 139.6917",
                "35.6895, Infinity",
            })
    void 値がない_数でない_範囲外は400にして値を応答にもログにも出さない(String latitude, String longitude, CapturedOutput output) {
        MvcTestResult result = post(latitude, longitude).exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(findInitialMapExtent);
        for (String value : new String[] {latitude, longitude}) {
            if (value != null && value.length() > 7) {
                assertThat(result).bodyText().doesNotContain(value);
                assertThat(output.getAll()).doesNotContain(value);
            }
        }
    }

    @Test
    void GETは受けず405にする() {
        MvcTestResult result =
                mvc.get().uri(URI + "?latitude=35.6895&longitude=139.6917").exchange();

        assertThat(result).hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
        verifyNoInteractions(findInitialMapExtent);
    }

    /// 現在地をフォームの本文で送る。`null` の項目は送らない。
    private MockMvcRequestBuilder post(String latitude, String longitude) {
        MockMvcRequestBuilder request = mvc.post()
                .uri(URI)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON);
        if (latitude != null) {
            request = request.param("latitude", latitude);
        }
        if (longitude != null) {
            request = request.param("longitude", longitude);
        }
        return request;
    }
}
