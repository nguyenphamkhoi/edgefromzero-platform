package com.edgefromzero.admin.auditlog.domain;

import java.time.Instant;
import java.util.UUID;

/** One audit-log row; {@code before} and {@code after} are JSON text without secrets, or null. */
public record AuditRecord(
        UUID id,
        UUID eventId,
        Instant occurredAt,
        UUID actorId,
        String actorLabel,
        String action,
        String targetType,
        String targetId,
        String ip,
        String before,
        String after,
        String module) {}
