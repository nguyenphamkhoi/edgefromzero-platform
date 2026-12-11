package com.edgefromzero.admin.auditlog.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** {@code GET /api/v1/admin/audit-log}: one page, newest first. */
public record AuditLogResponse(List<AuditLogItem> items, int page, int size, long total) {

    public record AuditLogItem(
            UUID id,
            Instant occurredAt,
            @Nullable UUID actorId,
            String actorLabel,
            String action,
            String targetType,
            String targetId,
            @Nullable String ip,
            @Nullable Map<String, Object> before,
            @Nullable Map<String, Object> after,
            String module) {}
}
