package com.edgefromzero.identity.dataexport.api;

import com.edgefromzero.identity.dataexport.domain.DataExport;
import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import java.time.Instant;
import java.util.UUID;

/** One row of {@code GET /api/v1/me/exports}; the storage key is never shown. */
public record ExportResponse(UUID id, ExportStatus status, Instant requestedAt, Instant readyAt, Instant expiresAt) {

    static ExportResponse of(DataExport export) {
        return new ExportResponse(
                export.id(), export.status(), export.requestedAt(), export.readyAt(), export.expiresAt());
    }
}
