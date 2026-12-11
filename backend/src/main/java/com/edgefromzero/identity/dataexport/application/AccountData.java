package com.edgefromzero.identity.dataexport.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The identity section of a data export: what the platform holds about the account, without any secret (no password
 * hash, token, TOTP secret or recovery code).
 */
public record AccountData(
        Account account,
        List<String> roles,
        boolean passwordSet,
        boolean totpEnabled,
        List<Sanction> sanctions,
        List<Session> sessions,
        List<OauthLink> oauthLinks,
        List<ExportRequest> dataExports) {

    public record Account(
            UUID id,
            String email,
            String handle,
            String displayName,
            String status,
            Instant emailVerifiedAt,
            String bio,
            String websiteUrl,
            String timeZone,
            int trustLevel,
            Instant createdAt,
            Instant lastLoginAt,
            Instant deletionDueAt) {}

    public record Session(
            UUID id, Instant createdAt, Instant lastUsedAt, Instant revokedAt, String ip, String userAgent) {}

    /** A sign-in provider linked to the account; `emailAtLink` is the address the provider verified then. */
    public record OauthLink(String provider, String emailAtLink, Instant linkedAt) {}

    /** A ban or mute the account received; `until` is null for a permanent ban, `liftedAt` null while it stands. */
    public record Sanction(String kind, String reason, Instant issuedAt, Instant until, Instant liftedAt) {}

    public record ExportRequest(UUID id, String status, Instant requestedAt, Instant readyAt, Instant expiresAt) {}
}
