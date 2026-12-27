package com.letsgofishing.spots.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.letsgofishing.TestcontainersConfiguration;
import com.letsgofishing.core.Coordinates;
import com.letsgofishing.spots.DuplicateSpotNameException;
import com.letsgofishing.spots.SpotDraft;
import com.letsgofishing.spots.SpotId;
import com.letsgofishing.spots.SpotType;
import com.letsgofishing.spots.domain.Spot;
import com.letsgofishing.spots.domain.SpotName;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 釣り場の永続化アダプタを、Flyway で作った PostgreSQL 17 に対して確かめる。
 *
 * <p>コンテキストが起動すること自体が、配列の列を含めて {@code ddl-auto=validate} が通ることの確認になる。
 *
 * <p>本番と同じく、アダプタの呼び出しごとに別のトランザクション（と永続化コンテキスト）で動かすため、テストのトランザクションは使わない。
 *
 * <p>根拠: spot-registry 要件 2.2、3.16、3.17、4.6、7.1、8.5、8.6
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, SpotPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SpotPersistenceAdapterTest {

    @Autowired
    SpotPersistenceAdapter adapter;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM spot");
    }

    @Test
    void 空のDBにマイグレーションが通り釣り場0件で始まる() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class);
        assertThat(applied).isEqualTo(1);
        assertThat(adapter.findAll()).isEmpty();
    }

    @Test
    void 新しい釣り場を保存すると同じ値で読み出せる() {
        Spot spot = spot("城ヶ島の堤防", "メモ", true, "ab");

        adapter.save(spot);

        assertThat(adapter.findById(spot.id())).contains(spot);
        assertThat(adapter.findAll()).containsExactly(spot);
    }

    @Test
    void メモと観測地点コードがない釣り場を保存するとnullのまま読み出せる() {
        Spot spot = spot("磯", null, false, null);

        adapter.save(spot);

        Spot loaded = adapter.findById(spot.id()).orElseThrow();
        assertThat(loaded).isEqualTo(spot);
        assertThat(loaded.memo()).isNull();
        assertThat(loaded.tideStationCode()).isNull();
    }

    @Test
    void 既存の釣り場を保存すると上書きされる() {
        Spot original = spot("城ヶ島の堤防", "メモ", true, "AB");
        adapter.save(original);

        Spot revised = original.revise(
                new SpotDraft("城ヶ島の磯", new Coordinates(34.5, 135.25), SpotType.ROCKY, List.of(359), null, false, null));
        adapter.save(revised);

        assertThat(adapter.findById(original.id())).contains(revised);
        assertThat(adapter.findAll()).hasSize(1);
    }

    @Test
    void 方位を4つ持つ釣り場を保存すると値の小さい順に読み出せ古い列には最も小さい方位が入る() {
        Spot spot = spot("城ヶ島の堤防", List.of(270, 0, 135, 90));

        adapter.save(spot);

        Spot loaded = adapter.findById(spot.id()).orElseThrow();
        assertThat(loaded).isEqualTo(spot);
        assertThat(loaded.seawardBearings().degrees()).containsExactly(0, 90, 135, 270);
        assertThat(storedBearings(spot.id())).containsExactly(0, 90, 135, 270);
        assertThat(storedOldBearing(spot.id())).isZero();
    }

    @Test
    void 上書きで方位の数を変えられる() {
        Spot original = spot("城ヶ島の堤防", List.of(45, 90, 180, 315));
        adapter.save(original);

        Spot fewer = original.revise(draft("城ヶ島の堤防", List.of(200)));
        adapter.save(fewer);
        assertThat(adapter.findById(original.id())).contains(fewer);
        assertThat(storedBearings(original.id())).containsExactly(200);
        assertThat(storedOldBearing(original.id())).isEqualTo(200);

        Spot more = fewer.revise(draft("城ヶ島の堤防", List.of(350, 10)));
        adapter.save(more);
        assertThat(adapter.findById(original.id())
                        .orElseThrow()
                        .seawardBearings()
                        .degrees())
                .containsExactly(10, 350);
        assertThat(storedBearings(original.id())).containsExactly(10, 350);
        assertThat(storedOldBearing(original.id())).isEqualTo(10);
    }

    @Test
    void 方位は新しい列だけから読み古い列の値は使わない() {
        UUID id = UUID.randomUUID();
        // 両方の列を書く INSERT ではトリガーが新しい列を上書きしない（V5）
        jdbcTemplate.update(
                "INSERT INTO spot (id, name, latitude, longitude, spot_type, seaward_bearing_deg,"
                        + " seaward_bearings_deg, comparison_target) VALUES (?, ?, ?, ?, ?, ?, ?::smallint[], ?)",
                id,
                "城ヶ島の磯",
                35.1,
                139.6,
                "ROCKY",
                5,
                "{90,270}",
                true);

        Spot loaded = adapter.findById(new SpotId(id)).orElseThrow();

        assertThat(loaded.seawardBearings().degrees()).containsExactly(90, 270);
    }

    @Test
    void 識別子で読み出すと存在しない場合は空になる() {
        assertThat(adapter.findById(SpotId.generate())).isEmpty();
    }

    @Test
    void 削除すると対象があればtrueで消え対象がなければfalseになる() {
        Spot spot = spot("城ヶ島の堤防", null, true, null);
        adapter.save(spot);

        assertThat(adapter.deleteById(spot.id())).isTrue();
        assertThat(adapter.findById(spot.id())).isEmpty();
        assertThat(adapter.deleteById(spot.id())).isFalse();
    }

    @Test
    void 名前の存在確認は除外する釣り場を判定から除く() {
        Spot spot = spot("城ヶ島の堤防", null, true, null);
        adapter.save(spot);
        SpotName name = new SpotName("城ヶ島の堤防");

        assertThat(adapter.existsByName(name, null)).isTrue();
        assertThat(adapter.existsByName(name, SpotId.generate())).isTrue();
        assertThat(adapter.existsByName(name, spot.id())).isFalse();
        assertThat(adapter.existsByName(new SpotName("別の釣り場"), null)).isFalse();
    }

    @Test
    void 同じ名前の2件目を保存すると重複の業務例外になり1件目だけが残る() {
        Spot first = spot("城ヶ島の堤防", null, true, null);
        adapter.save(first);
        Spot second = spot("城ヶ島の堤防", "別の釣り場", false, null);

        assertThatThrownBy(() -> adapter.save(second))
                .isInstanceOf(DuplicateSpotNameException.class)
                .hasMessageContaining("城ヶ島の堤防");

        assertThat(adapter.findAll()).containsExactly(first);
    }

    @Test
    void 呼び出し側のトランザクションの中でも重複はアダプタの中で業務例外になる() {
        Spot first = spot("城ヶ島の堤防", null, true, null);
        adapter.save(first);
        Spot second = spot("城ヶ島の堤防", null, true, null);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> adapter.save(second)))
                .isInstanceOf(DuplicateSpotNameException.class);

        assertThat(adapter.findAll()).containsExactly(first);
    }

    @Test
    void 日本周辺の外や長いメモの保存済みの行も読み出せる() {
        UUID id = UUID.randomUUID();
        String longMemo = "あ".repeat(1000);
        jdbcTemplate.update(
                "INSERT INTO spot (id, name, latitude, longitude, spot_type, seaward_bearing_deg, memo,"
                        + " comparison_target, tide_station_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                "ハワイの浜",
                21.3,
                -157.8,
                "SURF",
                0,
                longMemo,
                false,
                "Z9");

        Spot loaded = adapter.findById(new SpotId(id)).orElseThrow();

        assertThat(loaded.location()).isEqualTo(new Coordinates(21.3, -157.8));
        assertThat(loaded.type()).isEqualTo(SpotType.SURF);
        assertThat(loaded.seawardBearings().degrees()).containsExactly(0);
        assertThat(loaded.memo()).isEqualTo(longMemo);
        assertThat(loaded.comparisonTarget()).isFalse();
        assertThat(loaded.tideStationCode()).isNotNull();
        assertThat(loaded.tideStationCode().value()).isEqualTo("Z9");
        assertThat(adapter.findAll()).containsExactly(loaded);
    }

    @Test
    void 一覧は呼び出しのたびにDBの最新の状態を読む() {
        Spot spot = spot("城ヶ島の堤防", null, true, null);
        adapter.save(spot);
        assertThat(adapter.findAll()).containsExactly(spot);

        // 別の利用者（別の接続）の変更
        jdbcTemplate.update(
                "UPDATE spot SET comparison_target = false WHERE id = ?",
                spot.id().value());
        assertThat(adapter.findAll()).containsExactly(spot.withComparisonTarget(false));

        jdbcTemplate.update("DELETE FROM spot");
        assertThat(adapter.findAll()).isEmpty();
    }

    private List<Integer> storedBearings(SpotId id) {
        Short[] degrees = jdbcTemplate.queryForObject(
                "SELECT seaward_bearings_deg FROM spot WHERE id = ?",
                (rs, rowNum) -> (Short[]) rs.getArray(1).getArray(),
                id.value());
        assertThat(degrees).isNotNull();
        return Stream.of(degrees).map(Short::intValue).toList();
    }

    private @Nullable Integer storedOldBearing(SpotId id) {
        return jdbcTemplate.queryForObject(
                "SELECT seaward_bearing_deg FROM spot WHERE id = ?", Integer.class, id.value());
    }

    private static Spot spot(String name, List<Integer> seawardBearingsDeg) {
        return Spot.register(SpotId.generate(), draft(name, seawardBearingsDeg));
    }

    private static SpotDraft draft(String name, List<Integer> seawardBearingsDeg) {
        return new SpotDraft(
                name,
                new Coordinates(35.1234567, 139.6123456),
                SpotType.BREAKWATER,
                seawardBearingsDeg,
                null,
                true,
                null);
    }

    private static Spot spot(
            String name, @Nullable String memo, boolean comparisonTarget, @Nullable String tideStationCode) {
        return Spot.register(
                SpotId.generate(),
                new SpotDraft(
                        name,
                        new Coordinates(35.1234567, 139.6123456),
                        SpotType.BREAKWATER,
                        List.of(180),
                        memo,
                        comparisonTarget,
                        tideStationCode));
    }
}
