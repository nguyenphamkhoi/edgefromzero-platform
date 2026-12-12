package com.edgefromzero.identity.trustlevel.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** ADR 0012's rules with the default thresholds, on both sides of every threshold. */
class TrustLevelsTest {

    private static final TrustThresholds DEFAULTS = TrustThresholds.DEFAULTS;

    @ParameterizedTest(name = "read {0}, replies {1}, upheld {2}, days {3} -> {4}")
    @CsvSource({
        "0, 0, 0, 0, 0",
        "30, 5, 0, 2, 1",
        "29, 5, 0, 2, 0",
        "30, 4, 0, 2, 0",
        "30, 5, 0, 1, 0",
        "30, 20, 0, 10, 2",
        "30, 19, 0, 10, 1",
        "30, 20, 0, 9, 1",
        "30, 20, 1, 10, 1",
        "29, 20, 0, 10, 0",
        "30, 5, 3, 2, 1"
    })
    void computed_activityAroundEachThreshold_returnsHighestLevelMet(
            int readMinutes, long replies, long upheld, long days, int expected) {
        assertThat(TrustLevels.computed(DEFAULTS, readMinutes, replies, upheld, days))
                .isEqualTo(expected);
    }

    @Test
    void computed_lowerThresholds_promoteEarlier() {
        var lowered = new TrustThresholds(10, 2, 1, 3, 1, 1);

        assertThat(TrustLevels.computed(DEFAULTS, 10, 3, 1, 1)).isZero();
        assertThat(TrustLevels.computed(lowered, 10, 3, 1, 1)).isEqualTo(2);
        assertThat(TrustLevels.computed(lowered, 10, 2, 0, 1)).isEqualTo(1);
    }

    @Test
    void override_levelThree_isAlwaysLocked() {
        assertThat(TrustLevels.override(3, false)).isEqualTo(new TrustLevels.Setting(3, true));
        assertThat(TrustLevels.override(1, false)).isEqualTo(new TrustLevels.Setting(1, false));
        assertThat(TrustLevels.override(0, true)).isEqualTo(new TrustLevels.Setting(0, true));
    }

    @Test
    void override_levelOutOfRange_isRejected() {
        assertThatThrownBy(() -> TrustLevels.override(4, true)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TrustLevels.override(-1, true)).isInstanceOf(IllegalArgumentException.class);
    }
}
