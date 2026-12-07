package com.edgefromzero.identity.session.application;

import java.time.Instant;

/** Batched deletes of the job {@code identity.token-cleanup}; each returns the number of rows removed (at most {@code batch}). */
public interface TokenCleanupStore {

    int deleteRefreshTokensExpiredBefore(Instant cutoff, int batch);

    /** Tokens of sessions revoked before {@code revokedBefore} or last used before {@code unusedBefore}. */
    int deleteRefreshTokensOfStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch);

    /** The sessions themselves, once no token references them. */
    int deleteStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch);

    int deleteOneTimeTokensExpiredBefore(Instant cutoff, int batch);

    int deleteAttemptCountersStartedBefore(Instant cutoff, int batch);
}
