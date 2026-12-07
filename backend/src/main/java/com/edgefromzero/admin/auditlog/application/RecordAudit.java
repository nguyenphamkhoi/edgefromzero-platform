package com.edgefromzero.admin.auditlog.application;

import com.edgefromzero.admin.auditlog.domain.AuditRecord;
import com.edgefromzero.admin.auditlog.domain.SecretKeys;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.id.Ids;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns a {@code <module>.audit.recorded} envelope into one audit-log row (ADM-02). */
@Service
public class RecordAudit {

    private final AuditLogStore store;

    public RecordAudit(AuditLogStore store) {
        this.store = store;
    }

    /** Throws {@link IllegalArgumentException} when the envelope breaks the contract (dead letter at once, ADR 0004). */
    public void record(EventEnvelope event) {
        var payload = event.payload();
        if (payload == null || !payload.isObject()) {
            throw new IllegalArgumentException("Audit event " + event.eventId() + " has no payload object");
        }
        var action = required(payload, "action", event);
        var targetType = required(payload, "targetType", event);
        var targetId = required(payload, "targetId", event);
        var module = event.type().substring(0, event.type().indexOf('.'));
        var actorLabel = text(payload, "actorLabel");
        store.insertIfAbsent(new AuditRecord(
                Ids.newId(),
                event.eventId(),
                occurredAt(payload, event),
                actorId(payload, event),
                actorLabel == null ? "system" : actorLabel,
                action,
                targetType,
                targetId,
                text(payload, "ip"),
                json(payload.get("before")),
                json(payload.get("after")),
                module));
    }

    private static Instant occurredAt(JsonNode payload, EventEnvelope event) {
        var value = text(payload, "occurredAt");
        if (value == null) {
            return event.occurredAt();
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Audit event " + event.eventId() + " has a bad occurredAt");
        }
    }

    private static UUID actorId(JsonNode payload, EventEnvelope event) {
        var value = text(payload, "actorId");
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Audit event " + event.eventId() + " has a bad actorId");
        }
    }

    private static String json(JsonNode node) {
        var stripped = SecretKeys.strip(node);
        return stripped == null ? null : stripped.toString();
    }

    private static String required(JsonNode payload, String name, EventEnvelope event) {
        var value = text(payload, name);
        if (value == null) {
            throw new IllegalArgumentException("Audit event " + event.eventId() + " lacks " + name);
        }
        return value;
    }

    private static String text(JsonNode payload, String name) {
        var node = payload.get(name);
        if (node == null || node.isNull() || node.asText().isBlank()) {
            return null;
        }
        return node.asText();
    }
}
