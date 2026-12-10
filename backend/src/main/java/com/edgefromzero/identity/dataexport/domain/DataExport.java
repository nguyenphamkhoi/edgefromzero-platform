package com.edgefromzero.identity.dataexport.domain;

import java.time.Instant;
import java.util.UUID;

/** A row of {@code identity.data_exports}; {@code fileKey} is null until the ZIP exists and again once it was deleted. */
public record DataExport(
        UUID id,
        UUID userId,
        ExportStatus status,
        String fileKey,
        Instant requestedAt,
        Instant readyAt,
        Instant expiresAt) {}
