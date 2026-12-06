package com.edgefromzero.common.event;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The payload of {@code <module>.audit.recorded} version 1 (ARCHITECTURE 6.4).
 *
 * @param actorId the acting account, null for {@code system}
 * @param actorLabel the actor's handle, or {@code system}
 * @param action {@code <aggregate>.<verb>}, for example {@code user.banned}
 * @param targetType what was acted on, for example {@code user}
 * @param targetId the target's id as text
 * @param ip the request's address, null when there is none
 * @param before the state before the change, a JSON object without secrets (null when there was none)
 * @param after the state after the change, a JSON object without secrets (null when there is none)
 * @param occurredAt when the change happened
 */
public record AuditEntry(
        UUID actorId,
        String actorLabel,
        String action,
        String targetType,
        String targetId,
        String ip,
        Map<String, Object> before,
        Map<String, Object> after,
        Instant occurredAt) {

    public AuditEntry {
        require(actorLabel, "actorLabel");
        require(action, "action");
        require(targetType, "targetType");
        require(targetId, "targetId");
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt is required");
        }
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }
}
