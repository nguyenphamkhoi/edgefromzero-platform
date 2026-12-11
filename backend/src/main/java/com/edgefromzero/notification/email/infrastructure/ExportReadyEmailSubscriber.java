package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Sends the "your export is ready" email (IDN-12, ADR 0025). The event is sensitive and carries the recipient and the
 * single-use link, so the email goes out at once with {@code sendNow} and only the outcome is stored. Not transactional:
 * the inbox row is written after the send, and a failed send throws so the relay retries.
 */
@Component
public class ExportReadyEmailSubscriber {

    static final String TEMPLATE = "ACCOUNT_EXPORT_READY";
    private static final long DEFAULT_VALIDITY_HOURS = 24;

    /** The consumer's own view of {@code identity.export.ready} (no import from identity). */
    record ExportReady(UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "ExportReady[userId=" + userId + "]";
        }
    }

    private final EmailDeliveryService emails;
    private final ObjectMapper objectMapper;

    ExportReadyEmailSubscriber(EmailDeliveryService emails, ObjectMapper objectMapper) {
        this.emails = emails;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(
            name = "notification.export-ready-email",
            patterns = "identity.export.ready",
            schema = "notification",
            transactional = false)
    public void onExportReady(EventEnvelope event) {
        var payload = read(event);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "link", payload.link(),
                        "expiresInHours", validityHours(event, payload)));
    }

    private static long validityHours(EventEnvelope event, ExportReady payload) {
        if (payload.expiresAt() == null || event.occurredAt() == null) {
            return DEFAULT_VALIDITY_HOURS;
        }
        var hours = Duration.between(event.occurredAt(), payload.expiresAt()).toHours();
        return hours > 0 ? hours : DEFAULT_VALIDITY_HOURS;
    }

    private ExportReady read(EventEnvelope event) {
        try {
            return objectMapper.treeToValue(event.payload(), ExportReady.class);
        } catch (JsonProcessingException e) {
            // The payload holds an address and a token link: name only the event.
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
