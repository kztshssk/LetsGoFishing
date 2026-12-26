package com.letsgofishing.conditions.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * {@code tide_station} テーブルの行（V3__create_tide_station.sql、列名は V4__rename_conditions_columns.sql）。気象庁の一覧表の表記どおりの度・分を持つ。元にした年版の列（source_year）は使わないので写さない。アダプタの外に出さず、度への換算は {@link TideStationAdapter} で行う。
 *
 * <p>読み出しだけに使う。マスタの更新は運用者が SQL で行う（docs/operations/tide-stations.md）。整数の列は smallint なので short で持つ（ddl-auto=validate で型を照合する）。
 */
@Entity
@Table(name = "tide_station")
class TideStationJpaEntity {

    // 列の長さと桁数は、マイグレーションの列の定義に合わせる（ddl-auto=validate で照合する）
    private static final int NAME_LENGTH = 50;

    @Id
    @Column(name = "code", nullable = false, length = 2)
    private String code;

    @Column(name = "name", nullable = false, length = NAME_LENGTH)
    private String name;

    @Column(name = "latitude_degrees", nullable = false)
    private short latitudeDegrees;

    @Column(name = "latitude_minutes", nullable = false)
    private short latitudeMinutes;

    @Column(name = "longitude_degrees", nullable = false)
    private short longitudeDegrees;

    @Column(name = "longitude_minutes", nullable = false)
    private short longitudeMinutes;

    /** JPA のための構築子。 */
    protected TideStationJpaEntity() {}

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    short getLatitudeDegrees() {
        return latitudeDegrees;
    }

    short getLatitudeMinutes() {
        return latitudeMinutes;
    }

    short getLongitudeDegrees() {
        return longitudeDegrees;
    }

    short getLongitudeMinutes() {
        return longitudeMinutes;
    }
}
