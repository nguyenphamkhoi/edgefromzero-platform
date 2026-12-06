package com.edgefromzero.common.event;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/**
 * What a subscriber receives (ARCHITECTURE 6.3): the event id (UUID v7), the type
 * {@code <module>.<aggregate>.<past-tense-verb>}, the payload version, the time of the business change, the producing
 * module's schema and the payload as JSON.
 */
public record EventEnvelope(
        UUID eventId, String type, int version, Instant occurredAt, String producer, JsonNode payload) {}
