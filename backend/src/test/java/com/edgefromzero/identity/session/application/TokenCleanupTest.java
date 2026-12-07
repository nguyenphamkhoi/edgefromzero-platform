package com.edgefromzero.identity.session.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.signingkey.SigningKeyFixtures.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** IDN-04 clean-up with the clock: cut-offs and batching, no database. */
class TokenCleanupTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T10:00:00Z"));
    private final RecordingStore store = new RecordingStore();
    private final TokenCleanup cleanup = new TokenCleanup(store, clock);

    @Test
    void cleanUp_usesADayOfGraceAndThirtyDaysOfIdleness() {
        cleanup.cleanUp();

        var dayAgo = Instant.parse("2026-12-06T10:00:00Z");
        var thirtyDaysAgo = Instant.parse("2026-11-07T10:00:00Z");
        assertThat(store.calls)
                .containsExactly(
                        "refresh-expired " + dayAgo,
                        "refresh-stale " + dayAgo + " " + thirtyDaysAgo,
                        "sessions " + dayAgo + " " + thirtyDaysAgo,
                        "one-time " + dayAgo,
                        "counters " + dayAgo);
    }

    @Test
    void cleanUp_fullBatches_repeatUntilABatchIsNotFull() {
        store.refreshExpired = new int[] {TokenCleanup.BATCH, TokenCleanup.BATCH, 7};

        var deleted = cleanup.cleanUp();

        assertThat(deleted.refreshTokens()).isEqualTo(2 * TokenCleanup.BATCH + 7);
        assertThat(store.calls.stream()
                        .filter(c -> c.startsWith("refresh-expired"))
                        .count())
                .isEqualTo(3);
    }

    @Test
    void cleanUp_nothingToDelete_isIdempotent() {
        var first = cleanup.cleanUp();
        clock.advance(Duration.ofHours(1));
        var second = cleanup.cleanUp();

        assertThat(first).isEqualTo(new TokenCleanup.Deleted(0, 0, 0, 0)).isEqualTo(second);
    }

    private static final class RecordingStore implements TokenCleanupStore {
        final List<String> calls = new ArrayList<>();
        int[] refreshExpired = {0};
        int refreshExpiredCalls;

        @Override
        public int deleteRefreshTokensExpiredBefore(Instant cutoff, int batch) {
            calls.add("refresh-expired " + cutoff);
            return refreshExpiredCalls < refreshExpired.length ? refreshExpired[refreshExpiredCalls++] : 0;
        }

        @Override
        public int deleteRefreshTokensOfStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch) {
            calls.add("refresh-stale " + revokedBefore + " " + unusedBefore);
            return 0;
        }

        @Override
        public int deleteStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch) {
            calls.add("sessions " + revokedBefore + " " + unusedBefore);
            return 0;
        }

        @Override
        public int deleteOneTimeTokensExpiredBefore(Instant cutoff, int batch) {
            calls.add("one-time " + cutoff);
            return 0;
        }

        @Override
        public int deleteAttemptCountersStartedBefore(Instant cutoff, int batch) {
            calls.add("counters " + cutoff);
            return 0;
        }
    }
}
