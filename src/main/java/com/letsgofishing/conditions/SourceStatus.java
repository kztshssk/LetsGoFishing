package com.letsgofishing.conditions;

import java.time.ZonedDateTime;
import org.jspecify.annotations.Nullable;
import org.springframework.modulith.NamedInterface;

/**
 * 1 ソースの取得状態。
 *
 * @param state 正常・欠損・代替
 * @param fetchedAt 使ったデータの取得時刻。データがなければ null
 * @param stale 予報を取り直せず（再取得を控えている間か、取得に失敗した後）、保存していた予報で代用したなら true。保存期間内の予報でも true
 * @param problem 欠損・代替・古いデータの理由。なければ null
 */
@NamedInterface("query")
public record SourceStatus(
        SourceState state,
        @Nullable ZonedDateTime fetchedAt,
        boolean stale,
        @Nullable SourceProblem problem) {

    /**
     * 正常。保存期間内の予報か、新しく取得した値を使った。
     *
     * @param fetchedAt 使ったデータの取得時刻
     */
    public static SourceStatus ok(@Nullable ZonedDateTime fetchedAt) {
        return new SourceStatus(SourceState.OK, fetchedAt, false, null);
    }

    /**
     * 正常で古いデータ。予報を取り直せず、保存していた予報で代用した。
     *
     * @param fetchedAt 代用した予報の取得時刻
     * @param problem 取り直せなかった理由
     */
    public static SourceStatus stale(@Nullable ZonedDateTime fetchedAt, @Nullable SourceProblem problem) {
        return new SourceStatus(SourceState.OK, fetchedAt, true, problem);
    }

    /**
     * 欠損。値を得られなかった。
     *
     * @param problem 得られなかった理由
     */
    public static SourceStatus missing(@Nullable SourceProblem problem) {
        return new SourceStatus(SourceState.MISSING, null, false, problem);
    }

    /**
     * 代替。本来のソースの代わりに代替のソースを使った。取得時刻と古いデータかどうかは、代替のソースの取得状態から引き継ぐ。
     *
     * @param substitute 代替のソースの取得状態
     * @param problem 本来のソースを使えなかった理由
     */
    public static SourceStatus fallback(SourceStatus substitute, @Nullable SourceProblem problem) {
        return new SourceStatus(SourceState.FALLBACK, substitute.fetchedAt(), substitute.stale(), problem);
    }
}
