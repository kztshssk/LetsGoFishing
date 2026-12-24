package com.letsgofishing.comparison.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

/// 表示の設定の不変条件（日中の開始 < 終了、どの表示間隔でも日中に列がある、上限が 1 以上）を確かめる
/// （spot-comparison design「TimeSlotSelector」、spot-comparison 要件 9.6）。
class DisplaySettingsTest {

    private static final LocalTime START = LocalTime.of(5, 0);
    private static final LocalTime END = LocalTime.of(19, 0);

    @Test
    void 不変条件を満たせば作れる() {
        DisplaySettings settings = new DisplaySettings(1, START, END, 1);

        assertThat(settings.maxSpots()).isEqualTo(1);
        assertThat(settings.daytimeStart()).isEqualTo(START);
        assertThat(settings.daytimeEnd()).isEqualTo(END);
        assertThat(settings.maxConcurrentRequests()).isEqualTo(1);
    }

    @Test
    void 表示上限が1未満なら例外にする() {
        assertThatThrownBy(() -> new DisplaySettings(0, START, END, 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxSpots");
    }

    @Test
    void 同時に要求する釣り場数の上限が1未満なら例外にする() {
        assertThatThrownBy(() -> new DisplaySettings(10, START, END, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxConcurrentRequests");
    }

    @Test
    void 日中の開始が終了と同じなら例外にする() {
        assertThatThrownBy(() -> new DisplaySettings(10, START, START, 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("daytimeStart");
    }

    @Test
    void 日中の開始が終了より後なら例外にする() {
        assertThatThrownBy(() -> new DisplaySettings(10, END, START, 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("daytimeStart");
    }

    @Test
    void どれかの表示間隔で日中に列がなければ例外にする() {
        // 07:00〜08:00 は 1 時間ごとなら 7・8 時があるが、3 時間ごとでは 1 つもない
        assertThatThrownBy(() -> new DisplaySettings(10, LocalTime.of(7, 0), LocalTime.of(8, 0), 3))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("daytimeStart")
                .hasMessageContaining("daytimeEnd");
    }
}
