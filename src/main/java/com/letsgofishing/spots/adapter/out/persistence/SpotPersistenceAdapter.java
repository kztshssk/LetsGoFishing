package com.letsgofishing.spots.adapter.out.persistence;

import com.letsgofishing.spots.DuplicateSpotNameException;
import com.letsgofishing.spots.SpotId;
import com.letsgofishing.spots.SpotStorageException;
import com.letsgofishing.spots.application.SpotRepository;
import com.letsgofishing.spots.domain.SeawardBearings;
import com.letsgofishing.spots.domain.Spot;
import com.letsgofishing.spots.domain.SpotName;
import com.letsgofishing.spots.domain.TideStationCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 出力 port {@link SpotRepository} の JPA による実装。{@code spot} テーブルだけを読み書きする。
 *
 * <ul>
 *   <li>読み出した行は {@link Spot#restore} でドメインに戻す（業務ルールは再検査しない）
 *   <li>方位は新しい列 {@code seaward_bearings_deg} だけから読む。保存では新しい列に値の小さい順の配列を、古い列
 *       {@code seaward_bearing_deg} に最も小さい方位を書く（旧バージョンのタスクが読めるようにする）
 *   <li>保存は {@code saveAndFlush} で SQL をすぐに流し、一意制約の違反をこのアダプタの中で業務例外に変える
 *   <li>読み出しの失敗は変換しない（想定外の失敗として共通のハンドラで扱う）
 * </ul>
 *
 * <p>例外は上に投げ直すだけなので、ここではログを出さない（error-handling.md の「1 回だけ出す」）。
 */
@Component
public class SpotPersistenceAdapter implements SpotRepository {

    /** 名前の一意制約（V1__create_spot.sql）。 */
    static final String NAME_UNIQUE_CONSTRAINT = "spot_name_key";

    private final SpotJpaRepository jpaRepository;

    SpotPersistenceAdapter(SpotJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public List<Spot> findAll() {
        return jpaRepository.findAll().stream()
                .map(SpotPersistenceAdapter::toDomain)
                .toList();
    }

    @Override
    public Optional<Spot> findById(SpotId id) {
        return jpaRepository.findById(id.value()).map(SpotPersistenceAdapter::toDomain);
    }

    @Override
    public boolean existsByName(SpotName name, @Nullable SpotId excluding) {
        return excluding == null
                ? jpaRepository.existsByName(name.value())
                : jpaRepository.existsByNameAndIdNot(name.value(), excluding.value());
    }

    @Override
    public void save(Spot spot) {
        try {
            jpaRepository.saveAndFlush(toEntity(spot));
        } catch (DataIntegrityViolationException e) {
            if (isNameUniqueViolation(e)) {
                throw new DuplicateSpotNameException(spot.name().value());
            }
            throw new SpotStorageException("failed to save spot: " + spot.id().value(), e);
        } catch (DataAccessException e) {
            throw new SpotStorageException("failed to save spot: " + spot.id().value(), e);
        }
    }

    @Override
    public boolean deleteById(SpotId id) {
        if (!jpaRepository.existsById(id.value())) {
            return false;
        }
        jpaRepository.deleteById(id.value());
        return true;
    }

    private static boolean isNameUniqueViolation(DataIntegrityViolationException e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return NAME_UNIQUE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
            }
        }
        return false;
    }

    private static Spot toDomain(SpotJpaEntity entity) {
        return Spot.restore(
                entity.getId(),
                entity.getName(),
                entity.getLatitude(),
                entity.getLongitude(),
                entity.getSpotType(),
                toDegrees(entity.getSeawardBearingsDeg()),
                entity.getMemo(),
                entity.isComparisonTarget(),
                entity.getTideStationCode());
    }

    private static SpotJpaEntity toEntity(Spot spot) {
        TideStationCode tideStationCode = spot.tideStationCode();
        SeawardBearings seawardBearings = spot.seawardBearings();
        return new SpotJpaEntity(
                spot.id().value(),
                spot.name().value(),
                spot.location().latitude(),
                spot.location().longitude(),
                spot.type().name(),
                (short) seawardBearings.smallest().valueDeg(),
                toColumn(seawardBearings.degrees()),
                spot.memo(),
                spot.comparisonTarget(),
                tideStationCode == null ? null : tideStationCode.value());
    }

    private static List<Integer> toDegrees(short[] column) {
        List<Integer> degrees = new ArrayList<>(column.length);
        for (short degree : column) {
            degrees.add((int) degree);
        }
        return degrees;
    }

    private static short[] toColumn(List<Integer> degrees) {
        short[] column = new short[degrees.size()];
        for (int i = 0; i < column.length; i++) {
            column[i] = degrees.get(i).shortValue();
        }
        return column;
    }
}
