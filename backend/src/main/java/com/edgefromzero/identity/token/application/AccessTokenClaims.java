package com.edgefromzero.identity.token.application;

import java.util.List;
import java.util.UUID;

/** What an access token says about the member: user, session (refresh-token family), roles, permissions, second factor. */
public record AccessTokenClaims(
        UUID userId, UUID sessionId, List<String> roles, List<String> permissions, boolean mfa) {}
