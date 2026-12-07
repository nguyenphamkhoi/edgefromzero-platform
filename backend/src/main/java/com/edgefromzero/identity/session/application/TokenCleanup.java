package com.edgefromzero.identity.session.application;

import java.time.Clock;
import java.time.Duration;
import java.util.function.IntSupplier;
import org.springframework.stereotype.Component;

/**
 * Job {@code identity.token-cleanup} (ARCHITECTURE 11): refresh tokens expired more than a day ago, one-time tokens
 * past {@code expires_at} + 1 day, attempt counters whose window started more than a day ago (every window is at most an
 * hour), sessions revoked more than a day ago or unused for 30 days. Batches of 1000, each its own short transaction.
 */
@Component
public class TokenCleanup {

    static final Duration GRACE = Duration.ofDays(1);
    static final Duration SESSION_IDLE = Duration.ofDays(30);
    static final int BATCH = 1000;

    /** Rows removed per kind. */
    public record Deleted(int refreshTokens, int oneTimeTokens, int attemptCounters, int sessions) {}

    private final TokenCleanupStore store;
    private final Clock clock;

    public TokenCleanup(TokenCleanupStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public Deleted cleanUp() {
        var now = clock.instant();
        var cutoff = now.minus(GRACE);
        var idle = now.minus(SESSION_IDLE);
        var tokens = drain(() -> store.deleteRefreshTokensExpiredBefore(cutoff, BATCH))
                + drain(() -> store.deleteRefreshTokensOfStaleSessions(cutoff, idle, BATCH));
        var sessions = drain(() -> store.deleteStaleSessions(cutoff, idle, BATCH));
        var oneTime = drain(() -> store.deleteOneTimeTokensExpiredBefore(cutoff, BATCH));
        var counters = drain(() -> store.deleteAttemptCountersStartedBefore(cutoff, BATCH));
        return new Deleted(tokens, oneTime, counters, sessions);
    }

    private static int drain(IntSupplier batch) {
        var total = 0;
        int n;
        do {
            n = batch.getAsInt();
            total += n;
        } while (n >= BATCH);
        return total;
    }
}
