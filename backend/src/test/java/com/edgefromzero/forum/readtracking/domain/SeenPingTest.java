package com.edgefromzero.forum.readtracking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SeenPingTest {

    private static final Instant AT = Instant.parse("2026-12-11T23:59:30Z");

    @Test
    void create_negativePosition_isRejected() {
        assertThatThrownBy(() -> new SeenPing(-1, AT)).isInstanceOf(ReadPositionRejectedException.class);
    }

    @Test
    void checkWithin_upToTheHighestShownReply_isAcceptedAboveIsRejected() {
        assertThatCode(() -> new SeenPing(0, AT).checkWithin(0)).doesNotThrowAnyException();
        assertThatCode(() -> new SeenPing(5, AT).checkWithin(5)).doesNotThrowAnyException();
        assertThatThrownBy(() -> new SeenPing(6, AT).checkWithin(5))
                .isInstanceOf(ReadPositionRejectedException.class)
                .hasMessageContaining("at most 5");
    }

    @Test
    void day_isTheUtcDateOfThePing() {
        assertThat(new SeenPing(0, AT).day()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(new SeenPing(0, AT.plusSeconds(30)).day()).isEqualTo(LocalDate.of(2026, 12, 12));
    }

    @Test
    void minuteCountedBy_isSixtySecondsBeforeThePing() {
        assertThat(new SeenPing(0, AT).minuteCountedBy()).isEqualTo(AT.minusSeconds(60));
    }
}
