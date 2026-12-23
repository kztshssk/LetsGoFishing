package com.letsgofishing.comparison;

import org.jspecify.annotations.Nullable;

/// セルの条件。時間別の値と、そこから判定した 16 方位・風向の関係・潮位の動き（spot-comparison 要件 3.1、3.2）。
///
/// @param values 時間別の値。値なしの項目は null
/// @param windCompassPoint 風向の 16 方位。風向がなければ null
/// @param windRelation 風向と海側の方位の関係。風向がなければ null
/// @param tideMovement 潮位の動き。満潮・干潮がなく判定できなければ null
public record CellConditions(
        HourlyValues values,
        @Nullable CompassPoint windCompassPoint,
        @Nullable WindRelation windRelation,
        @Nullable TideMovement tideMovement) {}
