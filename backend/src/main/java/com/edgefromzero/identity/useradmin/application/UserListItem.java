package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One account as the admin list shows it. {@code email} and {@code handle} are null only for a {@code DELETED} account;
 * {@code banned} and {@code muted} mean an active sanction now.
 */
public record UserListItem(
        UUID id,
        @Nullable String email,
        @Nullable String handle,
        String displayName,
        List<String> roles,
        String status,
        boolean banned,
        boolean muted,
        Instant createdAt,
        @Nullable Instant lastLoginAt) {}
