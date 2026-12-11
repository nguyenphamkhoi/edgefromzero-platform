package com.edgefromzero.identity.dataexport.api;

import com.edgefromzero.identity.dataexport.domain.ExportStatus;
import java.util.UUID;

/** Answer of {@code POST /api/v1/me/exports}. */
public record ExportRequestedResponse(UUID id, ExportStatus status) {}
