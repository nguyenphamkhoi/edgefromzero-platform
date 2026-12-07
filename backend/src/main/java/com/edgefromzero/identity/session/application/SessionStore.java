package com.edgefromzero.identity.session.application;

import com.edgefromzero.identity.account.domain.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistence of sessions and their refresh tokens (tables {@code sessions}, {@code refresh_tokens}). */
public interface SessionStore {

    /** What a token says about a live (not deleted) account. */
    record Subject(String handle, String displayName, Set<Role> roles, boolean emailVerified) {}

    Optional<Subject> findSubject(UUID userId);

    void insertSession(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed, Instant now);

    void insertRefreshToken(String tokenHash, UUID sessionId, Instant issuedAt, Instant expiresAt);

    void markLogin(UUID userId, Instant now);
}
