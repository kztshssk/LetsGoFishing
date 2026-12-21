package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.SpotType;
import com.letsgofishing.comparison.WindRelation;
import com.letsgofishing.comparison.domain.ScoringParameters.WindDirectionScoring;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/// 風向と海側の方位から、向かい風・追い風・横風を判定する（spot-comparison 要件 3.2、5.3）。
class WindRelationRuleTest {

    private static final int HEAD_WIND_WITHIN_DEG = 45;
    private static final int TAIL_WIND_WITHIN_DEG = 30;

    private final WindRelationRule rule = new WindRelationRule(angles(HEAD_WIND_WITHIN_DEG, TAIL_WIND_WITHIN_DEG));

    @Test
    void 海側180度に対し風向180度は向かい風() {
        assertThat(rule.judge(180.0, 180)).isEqualTo(WindRelation.HEADWIND);
    }

    @Test
    void 海側180度に対し風向0度は追い風() {
        assertThat(rule.judge(0.0, 180)).isEqualTo(WindRelation.TAILWIND);
    }

    @Test
    void 海側180度に対し風向90度は横風() {
        assertThat(rule.judge(90.0, 180)).isEqualTo(WindRelation.CROSSWIND);
    }

    @ParameterizedTest(name = "海側180度に対し風向{0}度は{1}")
    @CsvSource({
        // 向かい風の角度（45 度）ちょうどは向かい風、その外は横風
        "135.0, HEADWIND",
        "225.0, HEADWIND",
        "134.9, CROSSWIND",
        "225.1, CROSSWIND",
        // 追い風の角度（180 度からの差が 30 度）ちょうどは追い風、その外は横風
        "30.0, TAILWIND",
        "330.0, TAILWIND",
        "30.1, CROSSWIND",
        "329.9, CROSSWIND",
    })
    void 角度の境目ちょうどは内側に含む(double windDirectionDeg, WindRelation expected) {
        assertThat(rule.judge(windDirectionDeg, 180)).isEqualTo(expected);
    }

    @Test
    void 零度と360度をまたぐ差は円周上の小さいほうで比べる() {
        WindRelationRule narrow = new WindRelationRule(angles(20, 20));

        assertThat(narrow.judge(350.0, 10)).isEqualTo(WindRelation.HEADWIND);
        assertThat(narrow.judge(10.0, 350)).isEqualTo(WindRelation.HEADWIND);
        assertThat(narrow.judge(360.0, 0)).isEqualTo(WindRelation.HEADWIND);
        // 海側 10 度の反対は 190 度。風向 170 度は反対から 20 度
        assertThat(narrow.judge(170.0, 10)).isEqualTo(WindRelation.TAILWIND);
    }

    @Test
    void 零度と360度をまたいでも角度の外なら横風() {
        WindRelationRule narrow = new WindRelationRule(angles(15, 15));

        assertThat(narrow.judge(350.0, 10)).isEqualTo(WindRelation.CROSSWIND);
    }

    private static WindDirectionScoring angles(int headWindWithinDeg, int tailWindWithinDeg) {
        return new WindDirectionScoring(
                headWindWithinDeg,
                tailWindWithinDeg,
                -10,
                5,
                3.0,
                Map.of(SpotType.BREAKWATER, 1.0, SpotType.ROCKY, 1.0, SpotType.SURF, 1.0));
    }
}
