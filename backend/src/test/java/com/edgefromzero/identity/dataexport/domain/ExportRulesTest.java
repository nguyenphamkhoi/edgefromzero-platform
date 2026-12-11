package com.edgefromzero.identity.dataexport.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ExportRulesTest {

    private static final Instant LAST = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    void tooSoon_withinTwentyFourHours_isTrue() {
        assertThat(ExportRules.tooSoon(LAST, LAST.plus(Duration.ofHours(23)).plusSeconds(3599)))
                .isTrue();
    }

    @Test
    void tooSoon_atTwentyFourHours_isFalse() {
        assertThat(ExportRules.tooSoon(LAST, LAST.plus(Duration.ofHours(24)))).isFalse();
    }

    @Test
    void expiresAt_isTwentyFourHoursAfterReady() {
        assertThat(ExportRules.expiresAt(LAST)).isEqualTo(Instant.parse("2026-12-11T10:00:00Z"));
    }
}
