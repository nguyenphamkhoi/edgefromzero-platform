package com.edgefromzero.identity.attempt.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AttemptStateTest {

    private static final Instant START = Instant.parse("2026-12-07T10:00:00Z");

    @Test
    void exceeds_atTheLimit_isFalseAndOneOverIsTrue() {
        assertThat(new AttemptState(5, START).exceeds(5)).isFalse();
        assertThat(new AttemptState(6, START).exceeds(5)).isTrue();
    }

    @Test
    void retryAfterSeconds_inTheWindow_isTheTimeLeft() {
        var state = new AttemptState(6, START);

        assertThat(state.retryAfterSeconds(Duration.ofHours(1), START.plusSeconds(600)))
                .isEqualTo(3000);
    }

    @Test
    void retryAfterSeconds_atTheEndOfTheWindow_isAtLeastOne() {
        var state = new AttemptState(6, START);

        assertThat(state.retryAfterSeconds(Duration.ofHours(1), START.plus(Duration.ofHours(1))))
                .isEqualTo(1);
    }

    @Test
    void registerByIp_buildsTheKeyOfTheSpec() {
        assertThat(AttemptKeys.registerByIp("203.0.113.9")).isEqualTo("register:ip:203.0.113.9");
    }
}
