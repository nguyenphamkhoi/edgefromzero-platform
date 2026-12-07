package com.edgefromzero.identity.token.application;

import java.util.List;
import java.util.UUID;

/**
 * What an access token says about the member: user, session (refresh-token family), roles, permissions, second factor,
 * and the {@code handle} and {@code displayName} the SPA shows (left out of the token when null).
 */
public record AccessTokenClaims(
        UUID userId,
        UUID sessionId,
        List<String> roles,
        List<String> permissions,
        boolean mfa,
        String handle,
        String displayName) {

    public AccessTokenClaims(UUID userId, UUID sessionId, List<String> roles, List<String> permissions, boolean mfa) {
        this(userId, sessionId, roles, permissions, mfa, null, null);
    }
}
