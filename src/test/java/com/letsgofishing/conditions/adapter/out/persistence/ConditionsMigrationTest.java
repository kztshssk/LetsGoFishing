package com.letsgofishing.conditions.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.TestcontainersConfiguration;
import java.util.List;
import java.util.Map;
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

/**
 * conditions の保存領域（V2 のキャッシュの表、V3 の観測地点マスタ、V4 の列名と制約名の変更）を、Flyway で作った PostgreSQL 17 に対して確かめる（marine-conditions 要件 4.7、7.7。ubiquitous-language のmarine-conditions 要件 5.4、5.5）。
 *
 * <p>制約の違反を 1 つのテストで続けて確かめるため、テストのトランザクションは使わない（違反でトランザクションが中断されるため）。
 *
 * <p>観測地点の期待値は、気象庁の「潮位表掲載地点一覧表（2026年）」（https://www.data.jma.go.jp/kaiyou/db/tide/suisan/station.php）から取った。
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConditionsMigrationTest {

    /** 2026 年版の掲載地点一覧表の地点数（番号 1〜239）。 */
    private static final int STATIONS_IN_2026_LIST = 239;

    /** V3 まで適用した状態から V4 を適用して値が保たれるかを確かめるための、別のスキーマ。 */
    private static final String UPGRADE_SCHEMA = "v4_upgrade_check";

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM forecast_cache");
        jdbcTemplate.update("DELETE FROM tide_table_cache");
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + UPGRADE_SCHEMA + " CASCADE");
    }

    @AfterEach
    void dropUpgradeSchema() {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + UPGRADE_SCHEMA + " CASCADE");
    }

    @Test
    void V4は列名を変えても既存のキャッシュの行と観測地点を保つ() {
        migrateUpgradeSchema("3");
        jdbcTemplate.update(
                "INSERT INTO " + UPGRADE_SCHEMA
                        + ".forecast_cache (kind, lat_key, lon_key, window_start, payload) VALUES ('WEATHER', 35.13, 139.61, DATE '2026-12-19', '{}')");
        jdbcTemplate.update(
                "INSERT INTO " + UPGRADE_SCHEMA
                        + ".forecast_cache (kind, lat_key, lon_key, last_failed_at) VALUES ('MARINE', -33.87, -151.21, TIMESTAMPTZ '2026-12-19T00:00:00Z')");

        migrateUpgradeSchema("4");

        assertThat(jdbcTemplate.queryForList(
                        "SELECT kind || ' ' || latitude_key || ' ' || longitude_key || ' ' || coalesce(payload, '-') FROM "
                                + UPGRADE_SCHEMA + ".forecast_cache ORDER BY kind",
                        String.class))
                .containsExactly("MARINE -33.87 -151.21 -", "WEATHER 35.13 139.61 {}");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM " + UPGRADE_SCHEMA + ".tide_station", Integer.class))
                .isEqualTo(STATIONS_IN_2026_LIST);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT name || ' ' || latitude_degrees || '-' || latitude_minutes || ' ' || longitude_degrees || '-'"
                                + " || longitude_minutes FROM " + UPGRADE_SCHEMA + ".tide_station WHERE code = 'QS'",
                        String.class))
                .isEqualTo("横浜 35-27 139-39");
    }

    @Test
    void V2からV4のマイグレーションが通る() {
        List<String> applied = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success AND version IN ('2', '3', '4') ORDER BY version",
                String.class);

        assertThat(applied).containsExactly("2", "3", "4");
    }

    @Test
    void 予報のキャッシュの表は設計どおりの列と主キーを持つ() {
        assertThat(columns("forecast_cache"))
                .containsExactly(
                        column("kind", "character varying(10)", false),
                        column("latitude_key", "numeric(5,2)", false),
                        column("longitude_key", "numeric(5,2)", false),
                        column("window_start", "date", true),
                        column("fetched_at", "timestamp with time zone", true),
                        column("payload", "text", true),
                        column("last_failed_at", "timestamp with time zone", true),
                        column("retry_not_before", "timestamp with time zone", true));
        assertThat(primaryKey("forecast_cache")).containsExactly("kind", "latitude_key", "longitude_key");
    }

    @Test
    void 予報のキャッシュは予報の種類をWEATHERとMARINEに限る() {
        jdbcTemplate.update(
                "INSERT INTO forecast_cache (kind, latitude_key, longitude_key) VALUES ('WEATHER', 35.12, 139.61)");
        jdbcTemplate.update(
                "INSERT INTO forecast_cache (kind, latitude_key, longitude_key) VALUES ('MARINE', 35.12, 139.61)");

        assertThatThrownBy(
                        () -> jdbcTemplate.update(
                                "INSERT INTO forecast_cache (kind, latitude_key, longitude_key) VALUES ('TIDE', 35.12, 139.61)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 潮位表のキャッシュの表は設計どおりの列と主キーを持つ() {
        assertThat(columns("tide_table_cache"))
                .containsExactly(
                        column("station_code", "character varying(2)", false),
                        column("year", "smallint", false),
                        column("status", "character varying(15)", false),
                        column("checked_at", "timestamp with time zone", false),
                        column("content", "text", true));
        assertThat(primaryKey("tide_table_cache")).containsExactly("station_code", "year");
    }

    @Test
    void 潮位表のキャッシュは状態をFOUNDとNOT_PUBLISHEDとFAILEDに限る() {
        for (String status : List.of("FOUND", "NOT_PUBLISHED", "FAILED")) {
            jdbcTemplate.update(
                    "INSERT INTO tide_table_cache (station_code, year, status, checked_at) VALUES ('WN', ?, ?, now())",
                    (short) (2000 + status.length()),
                    status);
        }

        assertThatThrownBy(
                        () -> jdbcTemplate.update(
                                "INSERT INTO tide_table_cache (station_code, year, status, checked_at) VALUES ('WN', 2030, 'UNKNOWN', now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 観測地点マスタの表は設計どおりの列と主キーを持つ() {
        assertThat(columns("tide_station"))
                .containsExactly(
                        column("code", "character varying(2)", false),
                        column("name", "character varying(50)", false),
                        column("latitude_degrees", "smallint", false),
                        column("latitude_minutes", "smallint", false),
                        column("longitude_degrees", "smallint", false),
                        column("longitude_minutes", "smallint", false),
                        column("source_year", "smallint", false));
        assertThat(primaryKey("tide_station")).containsExactly("code");
    }

    @Test
    void 予報のキャッシュと観測地点マスタの制約は列名に合わせた名前を持つ() {
        assertThat(constraints("forecast_cache"))
                .containsExactlyInAnyOrder("forecast_cache_kind_check", "forecast_cache_pkey");
        assertThat(constraints("tide_station"))
                .containsExactlyInAnyOrder(
                        "tide_station_latitude_degrees_check",
                        "tide_station_latitude_minutes_check",
                        "tide_station_longitude_degrees_check",
                        "tide_station_longitude_minutes_check",
                        "tide_station_pkey");
    }

    @Test
    void 観測地点マスタは度と分の範囲の外を受け付けない() {
        for (String values :
                List.of("91, 0, 140, 0", "35, 60, 140, 0", "35, 0, 181, 0", "35, 0, 140, 60", "-1, 0, 140, 0")) {
            assertThatThrownBy(() ->
                            jdbcTemplate.update("INSERT INTO tide_station VALUES ('X9', 'テスト', " + values + ", 2026)"))
                    .as(values)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void 観測地点の件数が2026年版の一覧表の地点数と一致し元の年版を持つ() {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM tide_station", Integer.class);
        List<Short> sourceYears =
                jdbcTemplate.queryForList("SELECT DISTINCT source_year FROM tide_station", Short.class);

        assertThat(count).isEqualTo(STATIONS_IN_2026_LIST);
        assertThat(sourceYears).containsExactly((short) 2026);
    }

    @Test
    void 全地点の地点記号が英大文字か数字の2文字で重複しない() {
        List<String> codes = jdbcTemplate.queryForList("SELECT code FROM tide_station", String.class);

        assertThat(codes)
                .hasSize(STATIONS_IN_2026_LIST)
                .doesNotHaveDuplicates()
                .allMatch(code -> code.matches("[A-Z0-9]{2}"));
    }

    @Test
    void 数件の地点が一覧表の表記どおりの名称と度分で入っている() {
        assertThat(station("WN")).isEqualTo(Map.of("name", "稚内", "lat", "45-24", "lon", "141-41"));
        assertThat(station("QS")).isEqualTo(Map.of("name", "横浜", "lat", "35-27", "lon", "139-39"));
        assertThat(station("D4")).isEqualTo(Map.of("name", "八丈島（八重根）", "lat", "33-6", "lon", "139-46"));
        assertThat(station("MC")).isEqualTo(Map.of("name", "南鳥島", "lat", "24-17", "lon", "153-59"));
        assertThat(station("YJ")).isEqualTo(Map.of("name", "与那国", "lat", "24-27", "lon", "122-57"));
        assertThat(station("FK")).isEqualTo(Map.of("name", "深浦", "lat", "40-39", "lon", "139-56"));
    }

    private List<String> columns(String table) {
        return jdbcTemplate.queryForList("""
                SELECT a.attname || ' ' || format_type(a.atttypid, a.atttypmod) || ' ' || CASE WHEN a.attnotnull THEN 'NOT NULL' ELSE 'NULL' END
                FROM pg_attribute a
                WHERE a.attrelid = ?::regclass AND a.attnum > 0 AND NOT a.attisdropped
                ORDER BY a.attnum
                """, String.class, table);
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

    private List<String> constraints(String table) {
        return jdbcTemplate.queryForList(
                "SELECT conname FROM pg_constraint WHERE conrelid = ?::regclass", String.class, table);
    }

    private static String column(String name, String type, boolean nullable) {
        return name + " " + type + " " + (nullable ? "NULL" : "NOT NULL");
    }

    private List<String> primaryKey(String table) {
        return jdbcTemplate.queryForList("""
                SELECT a.attname
                FROM pg_index i
                JOIN LATERAL unnest(i.indkey) WITH ORDINALITY AS k(attnum, position) ON true
                JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = k.attnum
                WHERE i.indrelid = ?::regclass AND i.indisprimary
                ORDER BY k.position
                """, String.class, table);
    }

    private Map<String, String> station(String code) {
        return jdbcTemplate.queryForObject(
                "SELECT name, latitude_degrees, latitude_minutes, longitude_degrees, longitude_minutes FROM tide_station WHERE code = ?",
                (rs, rowNum) -> Map.of(
                        "name", rs.getString("name"),
                        "lat", rs.getInt("latitude_degrees") + "-" + rs.getInt("latitude_minutes"),
                        "lon", rs.getInt("longitude_degrees") + "-" + rs.getInt("longitude_minutes")),
                code);
    }
}
