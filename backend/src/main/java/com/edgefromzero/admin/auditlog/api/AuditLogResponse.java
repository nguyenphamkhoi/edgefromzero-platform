package com.edgefromzero.admin.auditlog.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@code GET /api/v1/admin/audit-log}: one page, newest first. */
public record AuditLogResponse(List<AuditLogItem> items, int page, int size, long total) {

    public record AuditLogItem(
            UUID id,
            Instant occurredAt,
            UUID actorId,
            String actorLabel,
            String action,
            String targetType,
            String targetId,
            String ip,
            Map<String, Object> before,
            Map<String, Object> after,
            String module) {}
}
