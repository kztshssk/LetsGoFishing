package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.letsgofishing.comparison.TideEvent;
import com.letsgofishing.comparison.TideMovement;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/// 潮位の動きと前後の時間の判定を、前後の時間の内外と境目、上げ・下げ、日付の境目、満干なしで確かめる
/// （spot-comparison 要件 3.1、4.2、5.8、5.10）。
class TideMovementRuleTest {

    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Duration WINDOW = Duration.ofHours(1);

    // 12/21 23:30 干潮、12/22 6:00 満潮、12/22 12:00 干潮、12/22 18:00 満潮、12/23 0:30 干潮
    private static final List<TideEvent> HIGHS = List.of(event(22, 6, 0), event(22, 18, 0));
    private static final List<TideEvent> LOWS = List.of(event(21, 23, 30), event(22, 12, 0), event(23, 0, 30));

    @Test
    void 満潮の前後の時間内なら満潮付近() {
        assertThat(TideMovementRule.movement(at(22, 6, 30), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.NEAR_HIGH);
    }

    @Test
    void 干潮の前後の時間内なら干潮付近() {
        assertThat(TideMovementRule.movement(at(22, 11, 30), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.NEAR_LOW);
    }

    @Test
    void 前後の時間ちょうどの差は内側に含む() {
        assertThat(TideMovementRule.movement(at(22, 7, 0), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.NEAR_HIGH);
        assertThat(TideMovementRule.movement(at(22, 11, 0), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.NEAR_LOW);
    }

    @Test
    void 前後の時間を1分でも超えれば付近にしない() {
        assertThat(TideMovementRule.movement(at(22, 7, 1), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.FALLING);
    }

    @Test
    void 満潮と干潮の両方の前後の時間内なら近いほう() {
        List<TideEvent> highs = List.of(event(22, 6, 0));
        List<TideEvent> lows = List.of(event(22, 7, 0));
        Duration wide = Duration.ofHours(2);

        assertThat(TideMovementRule.movement(at(22, 6, 20), highs, lows, wide)).isEqualTo(TideMovement.NEAR_HIGH);
        assertThat(TideMovementRule.movement(at(22, 6, 40), highs, lows, wide)).isEqualTo(TideMovement.NEAR_LOW);
    }

    @Test
    void 前後の時間の外で次の満干が満潮なら上げ() {
        assertThat(TideMovementRule.movement(at(22, 15, 0), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.RISING);
    }

    @Test
    void 前後の時間の外で次の満干が干潮なら下げ() {
        assertThat(TideMovementRule.movement(at(22, 9, 0), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.FALLING);
    }

    @Test
    void 零時台は前日の満干を含めて決める() {
        // 前日 23:30 の干潮の前後の時間内
        assertThat(TideMovementRule.movement(at(22, 0, 0), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.NEAR_LOW);
        // 前日 23:30 の干潮から 1 時間半後で、次は 6:00 の満潮
        assertThat(TideMovementRule.movement(at(22, 1, 0), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.RISING);
    }

    @Test
    void 二十三時台は翌日の満干を含めて決める() {
        // 翌日 0:30 の干潮の前後の時間内
        assertThat(TideMovementRule.movement(at(22, 23, 30), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.NEAR_LOW);
        // 18:00 の満潮の後で、次は翌日 0:30 の干潮
        assertThat(TideMovementRule.movement(at(22, 22, 0), HIGHS, LOWS, WINDOW))
                .isEqualTo(TideMovement.FALLING);
    }

    @Test
    void 最後の満干より後は直前の満干が干潮なら上げ満潮なら下げ() {
        assertThat(TideMovementRule.movement(at(23, 3, 0), HIGHS, LOWS, WINDOW)).isEqualTo(TideMovement.RISING);
        assertThat(TideMovementRule.movement(at(22, 21, 0), HIGHS, List.of(event(22, 12, 0)), WINDOW))
                .isEqualTo(TideMovement.FALLING);
    }

    @Test
    void 満潮だけまたは干潮だけでも決める() {
        assertThat(TideMovementRule.movement(at(22, 3, 0), HIGHS, List.of(), WINDOW))
                .isEqualTo(TideMovement.RISING);
        assertThat(TideMovementRule.movement(at(22, 3, 0), List.of(), LOWS, WINDOW))
                .isEqualTo(TideMovement.FALLING);
    }

    @Test
    void 満干がなければ値なし() {
        assertThat(TideMovementRule.movement(at(22, 12, 0), List.of(), List.of(), WINDOW))
                .isNull();
    }

    @Test
    void 前後の時間内で最も近い時刻を返す() {
        List<ZonedDateTime> events = List.of(at(22, 6, 0), at(22, 7, 0), at(22, 17, 0));

        assertThat(TideMovementRule.nearest(at(22, 6, 40), events, WINDOW)).contains(at(22, 7, 0));
        assertThat(TideMovementRule.nearest(at(22, 6, 10), events, WINDOW)).contains(at(22, 6, 0));
    }

    @Test
    void 最も近い時刻は前後の時間ちょうどを含みそれを超えれば空() {
        List<ZonedDateTime> events = List.of(at(22, 6, 0));

        assertThat(TideMovementRule.nearest(at(22, 5, 0), events, WINDOW)).contains(at(22, 6, 0));
        assertThat(TideMovementRule.nearest(at(22, 7, 0), events, WINDOW)).contains(at(22, 6, 0));
        assertThat(TideMovementRule.nearest(at(22, 7, 1), events, WINDOW)).isEmpty();
    }

    @Test
    void 時刻がなければ最も近い時刻は空() {
        assertThat(TideMovementRule.nearest(at(22, 6, 0), List.of(), WINDOW)).isEmpty();
    }

    private static ZonedDateTime at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, TOKYO);
    }

    private static TideEvent event(int day, int hour, int minute) {
        return new TideEvent(at(day, hour, minute), 100.0);
    }
}
