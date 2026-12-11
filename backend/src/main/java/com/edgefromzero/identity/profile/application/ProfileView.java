package com.edgefromzero.identity.profile.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The account as its owner sees it ({@code GET /api/v1/me}). {@code avatarUrl} is {@code /media/<key>} or null. */
public record ProfileView(
        UUID id,
        String email,
        boolean emailVerified,
        String handle,
        String displayName,
        String bio,
        String websiteUrl,
        String timeZone,
        String avatarUrl,
        List<String> roles,
        int trustLevel,
        String status,
        Instant handleChangeableAt,
        Instant createdAt) {}
