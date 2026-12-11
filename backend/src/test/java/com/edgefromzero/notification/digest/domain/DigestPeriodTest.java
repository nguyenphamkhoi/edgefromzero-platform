package com.edgefromzero.notification.digest.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DigestPeriodTest {

    private static final Instant RUN = Instant.parse("2026-12-14T07:00:03Z");

    @Test
    void endingAt_daily_isTheDayBeforeTheRunOnItsUtcDate() {
        var period = DigestPeriod.endingAt(DigestFrequency.DAILY, RUN);

        assertThat(period.from()).isEqualTo(Instant.parse("2026-12-13T07:00:03Z"));
        assertThat(period.to()).isEqualTo(RUN);
        assertThat(period.start()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(period.label()).isEqualTo("daily");
    }

    @Test
    void endingAt_weekly_isTheSevenDaysBeforeTheRun() {
        var period = DigestPeriod.endingAt(DigestFrequency.WEEKLY, RUN);

        assertThat(period.from()).isEqualTo(Instant.parse("2026-12-07T07:00:03Z"));
        assertThat(period.start()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(period.label()).isEqualTo("weekly");
    }

    @Test
    void default_isWeekly() {
        assertThat(DigestFrequency.DEFAULT).isEqualTo(DigestFrequency.WEEKLY);
    }
}
