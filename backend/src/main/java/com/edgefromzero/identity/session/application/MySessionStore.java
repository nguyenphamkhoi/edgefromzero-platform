package com.edgefromzero.identity.session.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The member's own session rows (IDN-14); every call runs in the caller's transaction. */
public interface MySessionStore {

    /** A live session as stored; {@code userAgent} and {@code ip} may be null. */
    record Row(UUID id, String userAgent, String ip, Instant createdAt, Instant lastUsedAt) {}

    /** What a revoke removed, for the audit entry; {@code userAgent} may be null. */
    record Revoked(String userAgent) {}

    /**
     * Sessions of the member not revoked and with a refresh token still valid at {@code now}, most recently used first,
     * at most {@code limit}.
     */
    List<Row> findLive(UUID userId, Instant now, int limit);

    /** Revokes one live session of the member in one statement; empty when it is unknown, revoked or not theirs. */
    Optional<Revoked> revokeOwned(UUID userId, UUID sessionId, Instant now);
}
