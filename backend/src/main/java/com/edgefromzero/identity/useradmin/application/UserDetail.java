package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An account as an Administrator sees it: identity data only, never journal data (ADR 0024). */
public record UserDetail(
        UUID id,
        String email,
        String handle,
        String displayName,
        List<String> roles,
        String status,
        boolean banned,
        boolean muted,
        Instant createdAt,
        Instant lastLoginAt,
        Instant emailVerifiedAt,
        List<SessionInfo> sessions,
        List<OauthLinkInfo> oauthLinks,
        boolean totpEnabled,
        List<SanctionEntry> sanctions) {}
