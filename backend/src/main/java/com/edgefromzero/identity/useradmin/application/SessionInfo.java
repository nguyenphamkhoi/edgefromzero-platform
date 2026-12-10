package com.edgefromzero.identity.useradmin.application;

import java.time.Instant;
import java.util.UUID;

/** A live session of the account; the IP is personal data for Administrators only. */
public record SessionInfo(UUID id, String device, String ip, Instant lastUsedAt) {}
