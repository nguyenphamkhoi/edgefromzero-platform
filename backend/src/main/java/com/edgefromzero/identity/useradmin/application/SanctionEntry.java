package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.UUID;

/**
 * A sanction of the account, active or past. {@code issuedBy} and {@code liftedBy} are handles ({@code system} for an
 * expiry that was lifted by the platform); {@code until} null means permanent; {@code active} is true now.
 */
public record SanctionEntry(
        UUID id,
        String kind,
        String reason,
        Instant until,
        String issuedBy,
        Instant issuedAt,
        Instant liftedAt,
        String liftedBy,
        boolean active) {}
