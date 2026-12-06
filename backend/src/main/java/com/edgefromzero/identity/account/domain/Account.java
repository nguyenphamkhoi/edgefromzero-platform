package com.edgefromzero.identity.account.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Row of {@code identity.users} with its roles, as created by a registration: status {@code PENDING_VERIFICATION},
 * role {@code MEMBER}, trust level 0. The application generates the id (UUID v7) and passes the instant of its Clock.
 */
public record Account(
        UUID id,
        EmailAddress email,
        Handle handle,
        DisplayName displayName,
        AccountStatus status,
        Set<Role> roles,
        int trustLevel,
        Instant createdAt) {

    public static Account register(UUID id, EmailAddress email, Handle handle, DisplayName displayName, Instant now) {
        return new Account(
                id, email, handle, displayName, AccountStatus.PENDING_VERIFICATION, Set.of(Role.MEMBER), 0, now);
    }
}
