package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * An account as an Administrator sees it: identity data only, never journal data (ADR 0024). {@code trustLevelLocked}
 * (IDN-15) is shown to staff only: the nightly job leaves a locked level alone.
 */
public record UserDetail(
        UUID id,
        @Nullable String email,
        @Nullable String handle,
        String displayName,
        List<String> roles,
        String status,
        boolean banned,
        boolean muted,
        Instant createdAt,
        @Nullable Instant lastLoginAt,
        @Nullable Instant emailVerifiedAt,
        List<SessionInfo> sessions,
        List<OauthLinkInfo> oauthLinks,
        boolean totpEnabled,
        List<SanctionEntry> sanctions,
        int trustLevel,
        boolean trustLevelLocked) {}
