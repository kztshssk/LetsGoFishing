package com.letsgofishing.spots.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/**
 * {@code spot} テーブルの行（V1__create_spot.sql）。アダプタの外に出さず、ドメインとの変換は {@link SpotPersistenceAdapter} で行う。
 *
 * <p>識別子はアプリで決めるので、保存は Spring Data の merge（読み出してから INSERT か UPDATE）になる。
 */
@Entity
@Table(name = "spot")
class SpotJpaEntity {

    // 列の長さと桁数は、マイグレーションの列の定義に合わせる（ddl-auto=validate で照合する）
    private static final int NAME_LENGTH = 50;
    private static final int SPOT_TYPE_LENGTH = 20;
    private static final int MEMO_LENGTH = 1000;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = NAME_LENGTH)
    private String name;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    /** {@code SpotType} の定数名。 */
    @Column(name = "spot_type", nullable = false, length = SPOT_TYPE_LENGTH)
    private String spotType;

    /**
     * 改訂前の方位の列。読み出しには使わず、旧バージョンのタスクが読めるように最も小さい方位を書く（V5__add_spot_seaward_bearings.sql）。
     * 列が smallint なので short で持つ（ddl-auto=validate で型を照合する）。
     */
    @Column(name = "seaward_bearing_deg", nullable = false)
    private short seawardBearingDeg;

    /** 方位の並び（値の小さい順）。列が smallint[] なので short[] で持つ（V5__add_spot_seaward_bearings.sql）。 */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "seaward_bearings_deg", nullable = false)
    private short[] seawardBearingsDeg;

    @Column(name = "memo", length = MEMO_LENGTH)
    private @Nullable String memo;

    @Column(name = "comparison_target", nullable = false)
    private boolean comparisonTarget;

    @Column(name = "tide_station_code", length = 2)
    private @Nullable String tideStationCode;

    /** JPA のための構築子。 */
    protected SpotJpaEntity() {}

    SpotJpaEntity(
            UUID id,
            String name,
            double latitude,
            double longitude,
            String spotType,
            short seawardBearingDeg,
            short[] seawardBearingsDeg,
            @Nullable String memo,
            boolean comparisonTarget,
            @Nullable String tideStationCode) {
        this.id = id;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.spotType = spotType;
        this.seawardBearingDeg = seawardBearingDeg;
        this.seawardBearingsDeg = seawardBearingsDeg.clone();
        this.memo = memo;
        this.comparisonTarget = comparisonTarget;
        this.tideStationCode = tideStationCode;
    }

    UUID getId() {
        return id;
    }

    String getName() {
        return name;
    }

    double getLatitude() {
        return latitude;
    }

    double getLongitude() {
        return longitude;
    }

    String getSpotType() {
        return spotType;
    }

    short getSeawardBearingDeg() {
        return seawardBearingDeg;
    }

    short[] getSeawardBearingsDeg() {
        return seawardBearingsDeg.clone();
    }

    @Nullable
    String getMemo() {
        return memo;
    }

    boolean isComparisonTarget() {
        return comparisonTarget;
    }

    @Nullable
    String getTideStationCode() {
        return tideStationCode;
    }
}
