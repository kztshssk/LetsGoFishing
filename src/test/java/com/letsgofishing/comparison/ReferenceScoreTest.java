package com.letsgofishing.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/// 最大の加点・減点の項目の選び方を確かめる（spot-comparison 要件 6.2、design「参考スコアと根拠の型」）。
class ReferenceScoreTest {

    @Test
    void 点数が正で最大の項目を最大の加点にし負で最小の項目を最大の減点にする() {
        ReferenceScore.Scored scored = scored(5, -3, 10, -8, 0, 2, -1);

        assertThat(scored.topPlus()).map(ScoreBasis::item).contains(ScoringItem.WAVE_HEIGHT);
        assertThat(scored.topMinus()).map(ScoreBasis::item).contains(ScoringItem.PRECIPITATION);
    }

    @Test
    void 同点なら採点項目の順で先の項目を選ぶ() {
        ReferenceScore.Scored scored = scored(0, 7, -4, 0, 7, -4, 0);

        assertThat(scored.topPlus()).map(ScoreBasis::item).contains(ScoringItem.WIND_DIRECTION);
        assertThat(scored.topMinus()).map(ScoreBasis::item).contains(ScoringItem.WAVE_HEIGHT);
    }

    @Test
    void 根拠が採点項目の順に並んでいなくても同点は採点項目の順で先の項目を選ぶ() {
        List<ScoreBasis> bases = List.of(
                basis(ScoringItem.MAZUME, 6),
                basis(ScoringItem.TIDE_PHASE, -2),
                basis(ScoringItem.WIND_SPEED, 6),
                basis(ScoringItem.WIND_DIRECTION, -2));
        ReferenceScore.Scored scored = ReferenceScore.Scored.of(58, 50, 58, false, bases);

        assertThat(scored.topPlus()).map(ScoreBasis::item).contains(ScoringItem.WIND_SPEED);
        assertThat(scored.topMinus()).map(ScoreBasis::item).contains(ScoringItem.WIND_DIRECTION);
    }

    @Test
    void 加点の項目がなければ最大の加点はなく減点の項目がなければ最大の減点はない() {
        ReferenceScore.Scored onlyMinus = scored(0, -3, 0, 0, 0, 0, 0);
        ReferenceScore.Scored onlyPlus = scored(0, 0, 0, 4, 0, 0, 0);
        ReferenceScore.Scored zero = scored(0, 0, 0, 0, 0, 0, 0);

        assertThat(onlyMinus.topPlus()).isEmpty();
        assertThat(onlyMinus.topMinus()).map(ScoreBasis::item).contains(ScoringItem.WIND_DIRECTION);
        assertThat(onlyPlus.topPlus()).map(ScoreBasis::item).contains(ScoringItem.PRECIPITATION);
        assertThat(onlyPlus.topMinus()).isEmpty();
        assertThat(zero.topPlus()).isEmpty();
        assertThat(zero.topMinus()).isEmpty();
    }

    @Test
    void 根拠は変更できないリストで持つ() {
        List<ScoreBasis> bases = new ArrayList<>(List.of(basis(ScoringItem.WIND_SPEED, 1)));
        ReferenceScore.Scored scored = ReferenceScore.Scored.of(51, 50, 51, false, bases);

        bases.clear();

        assertThat(scored.bases()).hasSize(1);
    }

    @Test
    void 範囲に収める前の合計と参考スコアが違うときだけ収めたことにする() {
        List<ScoreBasis> bases = List.of(basis(ScoringItem.WIND_SPEED, 1));

        assertThat(ReferenceScore.Scored.of(100, 50, 112, false, bases).clamped())
                .isTrue();
        assertThat(ReferenceScore.Scored.of(0, 50, -20, false, bases).clamped()).isTrue();
        assertThat(ReferenceScore.Scored.of(100, 50, 100, false, bases).clamped())
                .isFalse();
    }

    /// 採点項目の順に 7 項目の点数を並べた採点の結果。判定は選び方に関わらないのでデータなしで代用する。
    private static ReferenceScore.Scored scored(int... points) {
        ScoringItem[] items = ScoringItem.values();
        List<ScoreBasis> bases = IntStream.range(0, items.length)
                .mapToObj(i -> basis(items[i], points[i]))
                .toList();
        int total = 50 + Arrays.stream(points).sum();
        return ReferenceScore.Scored.of(Math.clamp(total, 0, 100), 50, total, false, bases);
    }

    private static ScoreBasis basis(ScoringItem item, int points) {
        return new ScoreBasis(item, points, new Judgement.NoData());
    }
}
