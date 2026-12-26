package com.letsgofishing.spots.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.LetsGoFishingApplication;
import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.SpotDraft;
import com.letsgofishing.spots.SpotId;
import com.letsgofishing.spots.SpotType;
import com.letsgofishing.spots.application.SpotRepository;
import com.letsgofishing.spots.domain.Spot;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * アプリを止めて起動し直しても、保存した釣り場が残ることを確かめる（spot-registry 要件 8.6）。
 *
 * <p>同じ PostgreSQL のコンテナに対してアプリのコンテキストを 2 回起動する。2 回目の起動では Flyway が適用済みのマイグレーションを再実行しない。
 */
class SpotPersistenceRestartTest {

    /** compose.yaml の services.postgres.image と揃える。 */
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:17.12"));

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void アプリを起動し直しても保存した釣り場を読める() {
        Spot spot = Spot.register(
                SpotId.generate(),
                new SpotDraft(
                        "城ヶ島の堤防", new Coordinates(35.13, 139.61), SpotType.BREAKWATER, List.of(180), "メモ", true, "AB"));

        try (ConfigurableApplicationContext first = startApplication()) {
            first.getBean(SpotRepository.class).save(spot);
        }

        try (ConfigurableApplicationContext second = startApplication()) {
            SpotRepository repository = second.getBean(SpotRepository.class);
            assertThat(repository.findById(spot.id())).contains(spot);
            assertThat(repository.findAll()).containsExactly(spot);
        }
    }

    private static ConfigurableApplicationContext startApplication() {
        return new SpringApplicationBuilder(LetsGoFishingApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "spring.docker.compose.enabled=false")
                .run();
    }
}
