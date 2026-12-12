package com.edgefromzero.identity.sanction.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * ADM-04: one active Mute as staff see it in the moderation workspace; {@code issuedBy} is the issuer's handle (the raw
 * value, an account id or {@code system}, when it names no live account), as on IDN-16's sanction view.
 */
public record ActiveMute(
        UUID userId,
        String handle,
        String displayName,
        String reason,
        @Nullable Instant until,
        String issuedBy,
        Instant issuedAt) {}
