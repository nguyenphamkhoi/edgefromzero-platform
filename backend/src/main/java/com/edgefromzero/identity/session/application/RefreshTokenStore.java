package com.edgefromzero.identity.session.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The rows a refresh touches (tables {@code refresh_tokens}, {@code sessions}); every call runs in the caller's transaction. */
public interface RefreshTokenStore {

    /** A refresh token with the facts of its session. */
    record TokenRow(
            String tokenHash,
            UUID sessionId,
            UUID userId,
            Instant expiresAt,
            Instant usedAt,
            Instant sessionRevokedAt,
            boolean mfaPassed) {}

    /** Reads the token row {@code FOR UPDATE}: a second caller with the same hash waits until the first one commits. */
    Optional<TokenRow> lockByHash(String tokenHash);

    void markUsed(String tokenHash, Instant usedAt, String replacedByHash);

    /** Sets {@code last_used_at}; the {@code ip} is replaced only when one is given. */
    void touchSession(UUID sessionId, Instant now, String ip);

    void revokeSession(UUID sessionId, Instant now);

    /** Revokes every live session of the account except {@code keepSessionId}; returns how many were revoked. */
    int revokeOtherSessions(UUID userId, UUID keepSessionId, Instant now);

    /** Revokes every live session of the account in one statement; returns how many were revoked. */
    int revokeAllSessions(UUID userId, Instant now);
}
