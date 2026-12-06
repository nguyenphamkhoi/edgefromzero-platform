package com.edgefromzero.common.event;

import com.edgefromzero.common.id.Ids;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the event of a business change into {@code <schema>.outbox_events}, in the caller's transaction: the event
 * exists if and only if the change committed. Without an active transaction the call fails ({@code MANDATORY}).
 */
@Component
public class OutboxPublisher {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public OutboxPublisher(JdbcTemplate jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Publishes an event; returns its id. {@code type} is {@code <module>.<aggregate>.<past-tense-verb>}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID publish(String schema, String type, int version, Object payload) {
        return write(schema, type, version, payload, false);
    }

    /**
     * Publishes an event that carries a single-use link or an email address (ADR 0025): its row is deleted after
     * delivery and never leaves a copy in a dead letter.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID publishSensitive(String schema, String type, int version, Object payload) {
        return write(schema, type, version, payload, true);
    }

    private UUID write(String schema, String type, int version, Object payload, boolean sensitive) {
        EventSchemas.require(schema);
        if (type == null || type.isBlank() || type.length() > 120) {
            throw new IllegalArgumentException("An event type has 1 to 120 characters");
        }
        var id = Ids.newId();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO " + schema + ".outbox_events (id, event_type, event_version, payload, sensitive, status,"
                        + " attempts, next_attempt_at, created_at) VALUES (?, ?, ?, CAST(? AS JSONB), ?, 'PENDING', 0,"
                        + " ?, ?)",
                id,
                type,
                version,
                json(payload),
                sensitive,
                now,
                now);
        return id;
    }

    private String json(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("The event payload is not JSON", e);
        }
    }
}
