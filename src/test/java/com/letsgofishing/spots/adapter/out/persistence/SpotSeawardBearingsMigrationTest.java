package com.letsgofishing.spots.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/// 方位の配列の列を足す V5 を、Flyway で作った PostgreSQL 17 に対して確かめる（spot-registry 要件 3.17、8.5、8.6、
/// spot-registry design「方位の列の移行」）。
///
/// 既存の方位の引き継ぎは、V4 まで適用した別のスキーマに行を入れてから V5 を適用して確かめる。旧バージョンの書き込みの同期と CHECK は、
/// すべてのマイグレーションを適用した既定のスキーマで確かめる。制約の違反を 1 つのテストで続けて確かめるため、テストのトランザクションは使わない。
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SpotSeawardBearingsMigrationTest {

    /// V4 まで適用した状態から V5 を適用して方位が引き継がれるかを確かめるための、別のスキーマ。
    private static final String UPGRADE_SCHEMA = "v5_upgrade_check";

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM spot");
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + UPGRADE_SCHEMA + " CASCADE");
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM spot");
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + UPGRADE_SCHEMA + " CASCADE");
    }

    @Test
    void V5は既存の釣り場の方位をただ1つの方位の並びとして引き継ぐ() {
        migrateUpgradeSchema("4");
        jdbcTemplate.update("INSERT INTO " + UPGRADE_SCHEMA
                + ".spot (id, name, latitude, longitude, spot_type, seaward_bearing_deg)"
                + " VALUES (gen_random_uuid(), '城ヶ島の堤防', 35.13, 139.61, 'BREAKWATER', 90)");
        jdbcTemplate.update("INSERT INTO " + UPGRADE_SCHEMA
                + ".spot (id, name, latitude, longitude, spot_type, seaward_bearing_deg)"
                + " VALUES (gen_random_uuid(), '真鶴の磯', 35.15, 139.14, 'ROCKY', 0)");

        migrateUpgradeSchema("5");

        assertThat(jdbcTemplate.queryForList(
                        "SELECT name || ' ' || seaward_bearings_deg::text || ' ' || seaward_bearing_deg FROM "
                                + UPGRADE_SCHEMA + ".spot ORDER BY name",
                        String.class))
                .containsExactly("城ヶ島の堤防 {90} 90", "真鶴の磯 {0} 0");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT format_type(atttypid, atttypmod) || ' ' || attnotnull FROM pg_attribute"
                                + " WHERE attrelid = ?::regclass AND attname = 'seaward_bearings_deg'",
                        String.class,
                        UPGRADE_SCHEMA + ".spot"))
                .isEqualTo("smallint[] true");
    }

    @Test
    void 新しい列を含まない旧バージョンの登録では新しい列が古い列の方位1つの並びになる() {
        UUID id = insertOldVersion("城ヶ島の堤防", 135);

        assertThat(bearings(id)).isEqualTo("{135} 135");
    }

    @Test
    void 古い列だけを書く旧バージョンの編集では新しい列が古い列の方位1つの並びになる() {
        UUID id = insertNewVersion("東西に海がある桟橋", "{90,270}", 90);

        jdbcTemplate.update("UPDATE spot SET seaward_bearing_deg = 200 WHERE id = ?", id);

        assertThat(bearings(id)).isEqualTo("{200} 200");
    }

    @Test
    void 両方の列を書く編集ではトリガーが新しい列を上書きしない() {
        UUID id = insertOldVersion("城ヶ島の堤防", 180);

        jdbcTemplate.update(
                "UPDATE spot SET seaward_bearings_deg = '{90,270}', seaward_bearing_deg = 90 WHERE id = ?", id);

        assertThat(bearings(id)).isEqualTo("{90,270} 90");
    }

    @Test
    void 方位を変えない編集では方位の並びが変わらない() {
        UUID id = insertNewVersion("東西に海がある桟橋", "{90,270}", 90);

        jdbcTemplate.update("UPDATE spot SET name = '東西に海がある長い桟橋' WHERE id = ?", id);
        jdbcTemplate.update("UPDATE spot SET seaward_bearings_deg = '{90,180,270}' WHERE id = ?", id);

        assertThat(bearings(id)).isEqualTo("{90,180,270} 90");
    }

    @Test
    void 新しい列を含む登録は送った方位の並びのまま入る() {
        UUID id = insertNewVersion("四方に海がある防波堤", "{0,90,180,359}", 0);

        assertThat(bearings(id)).isEqualTo("{0,90,180,359} 0");
    }

    @Test
    void 方位の並びのCHECKは0個と5つと範囲の外とNULLの要素を受け付けない() {
        for (String bearingsDeg : List.of("{}", "{0,90,180,270,359}", "{360}", "{-1}", "{90,NULL}")) {
            assertThatThrownBy(() -> insertNewVersion("釣り場 " + bearingsDeg, bearingsDeg, 90))
                    .as(bearingsDeg)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM spot", Integer.class))
                .isZero();
    }

    @Test
    void 方位の並びはNULLにできない() {
        UUID id = insertOldVersion("城ヶ島の堤防", 180);

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE spot SET seaward_bearings_deg = NULL WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 方位の並びのCHECKは設計どおりの名前を持つ() {
        assertThat(jdbcTemplate.queryForList(
                        "SELECT conname FROM pg_constraint WHERE conrelid = 'spot'::regclass AND contype = 'c'",
                        String.class))
                .contains("spot_seaward_bearing_deg_check", "spot_seaward_bearings_deg_check");
    }

    /// 旧バージョンの登録と同じく、新しい列を含まずに行を入れる。
    private UUID insertOldVersion(String name, int seawardBearingDeg) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO spot (id, name, latitude, longitude, spot_type, seaward_bearing_deg)"
                        + " VALUES (?, ?, 35.13, 139.61, 'BREAKWATER', ?)",
                id,
                name,
                seawardBearingDeg);
        return id;
    }

    /// この改訂のコードと同じく、両方の列を書いて行を入れる。
    private UUID insertNewVersion(String name, String seawardBearingsDeg, int seawardBearingDeg) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO spot (id, name, latitude, longitude, spot_type, seaward_bearings_deg, seaward_bearing_deg)"
                        + " VALUES (?, ?, 35.13, 139.61, 'BREAKWATER', ?::smallint[], ?)",
                id,
                name,
                seawardBearingsDeg,
                seawardBearingDeg);
        return id;
    }

    /// 新しい列（配列の文字列表現）と古い列を空白でつないで返す。
    private String bearings(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT seaward_bearings_deg::text || ' ' || seaward_bearing_deg FROM spot WHERE id = ?",
                String.class,
                id);
    }

    private void migrateUpgradeSchema(String target) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(UPGRADE_SCHEMA)
                .createSchemas(true)
                .target(target)
                .load()
                .migrate();
    }
}
