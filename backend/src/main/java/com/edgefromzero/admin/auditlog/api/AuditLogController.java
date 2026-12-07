package com.edgefromzero.admin.auditlog.api;

import com.edgefromzero.admin.auditlog.application.AuditLogQuery;
import com.edgefromzero.admin.auditlog.application.AuditLogStore;
import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ADM-02: an Administrator reads the audit log. The read itself is not audited. */
@RestController
@RequestMapping("/api/v1/admin/audit-log")
class AuditLogController {

    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {};

    private final AuditLogQuery query;
    private final ObjectMapper objectMapper;

    AuditLogController(AuditLogQuery query, ObjectMapper objectMapper) {
        this.query = query;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    AuditLogResponse list(
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        var filter = new AuditLogStore.Filter(
                actorId, blankToNull(action), blankToNull(targetType), blankToNull(targetId), from, to);
        var result = query.search(filter, page, size);
        return new AuditLogResponse(
                result.items().stream().map(this::item).toList(), result.page(), result.size(), result.total());
    }

    private AuditLogResponse.AuditLogItem item(AuditRecord r) {
        return new AuditLogResponse.AuditLogItem(
                r.id(),
                r.occurredAt(),
                r.actorId(),
                r.actorLabel(),
                r.action(),
                r.targetType(),
                r.targetId(),
                r.ip(),
                map(r.before()),
                map(r.after()),
                r.module());
    }

    private Map<String, Object> map(String json) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, OBJECT);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored audit JSON is unreadable", e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
