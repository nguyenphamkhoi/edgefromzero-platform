package com.edgefromzero.identity.profile.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The account as its owner sees it ({@code GET /api/v1/me}). {@code avatarUrl} is {@code /media/<key>} or null. */
public record ProfileView(
        UUID id,
        String email,
        boolean emailVerified,
        String handle,
        String displayName,
        @Nullable String bio,
        @Nullable String websiteUrl,
        String timeZone,
        @Nullable String avatarUrl,
        List<String> roles,
        int trustLevel,
        String status,
        @Nullable Instant handleChangeableAt,
        Instant createdAt) {}
