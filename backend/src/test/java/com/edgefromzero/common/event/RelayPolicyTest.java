package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RelayPolicyTest {

    @Test
    void backoff_firstFailedRounds_doublesFromOneSecond() {
        assertThat(RelayPolicy.backoff(1)).isEqualTo(Duration.ofSeconds(1));
        assertThat(RelayPolicy.backoff(2)).isEqualTo(Duration.ofSeconds(2));
        assertThat(RelayPolicy.backoff(3)).isEqualTo(Duration.ofSeconds(4));
    }

    @Test
    void backoff_manyFailedRounds_stopsAtFiveMinutes() {
        assertThat(RelayPolicy.backoff(9)).isEqualTo(Duration.ofSeconds(256));
        assertThat(RelayPolicy.backoff(10)).isEqualTo(Duration.ofMinutes(5));
        assertThat(RelayPolicy.backoff(500)).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void backoff_zeroFailedRounds_isRejected() {
        assertThatThrownBy(() -> RelayPolicy.backoff(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void next_noRetryableFailure_finishes() {
        assertThat(RelayPolicy.next(1, 0)).isEqualTo(RelayPolicy.Next.FINISH);
    }

    @Test
    void next_retryableFailureWithRoundsLeft_retries() {
        assertThat(RelayPolicy.next(1, 1)).isEqualTo(RelayPolicy.Next.RETRY);
        assertThat(RelayPolicy.next(2, 2)).isEqualTo(RelayPolicy.Next.RETRY);
    }

    @Test
    void next_thirdFailedRound_finishesWithDeadLetters() {
        assertThat(RelayPolicy.next(3, 1)).isEqualTo(RelayPolicy.Next.FINISH);
    }

    @Test
    void isContractError_onlyIllegalArgument() {
        assertThat(RelayPolicy.isContractError(new IllegalArgumentException("x")))
                .isTrue();
        assertThat(RelayPolicy.isContractError(new IllegalStateException("x"))).isFalse();
        assertThat(RelayPolicy.isContractError(new IOException("x"))).isFalse();
    }

    @Test
    void describe_foreignException_hidesTheMessage() {
        var text = RelayPolicy.describe(new IllegalStateException("user@example.com"));

        assertThat(text).isEqualTo("java.lang.IllegalStateException");
    }

    @Test
    void describe_ownException_keepsTheMessage() {
        var text = RelayPolicy.describe(new com.edgefromzero.common.error.BusinessException(
                com.edgefromzero.common.error.CommonErrorCode.NOT_FOUND, "missing reply"));

        assertThat(text).contains("missing reply");
    }

    @Test
    void describe_longMessage_isCutAtFourThousandCharacters() {
        var text = RelayPolicy.describe(new com.edgefromzero.common.error.BusinessException(
                com.edgefromzero.common.error.CommonErrorCode.NOT_FOUND, "x".repeat(5000)));

        assertThat(text).hasSize(4000);
    }
}
