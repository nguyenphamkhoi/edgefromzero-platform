package com.edgefromzero.notification.newsletter.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.domain.SeedTemplates;
import com.edgefromzero.notification.newsletter.domain.ConfirmToken;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Sends the Double opt-in email of NTF-06 (Phase 2 plan decision 29). The event is sensitive and carries the address
 * and the link, so the email goes out at once with {@code sendNow} and only the outcome is stored: the link is never
 * written to a delivery row. Not transactional: the inbox row is written after the send, and a failed send throws so
 * the relay retries.
 */
@Component
public class NewsletterConfirmationEmailSubscriber {

    private static final long MINUTES_PER_DAY = 24 * 60;

    /** The consumer's own view of {@code notification.newsletter.confirmation-requested} (v1). */
    record ConfirmationRequested(UUID subscriberId, String email, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "ConfirmationRequested[subscriberId=" + subscriberId + "]";
        }
    }

    private final EmailDeliveryService emails;
    private final ObjectMapper objectMapper;

    NewsletterConfirmationEmailSubscriber(EmailDeliveryService emails, ObjectMapper objectMapper) {
        this.emails = emails;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(
            name = "notification.newsletter-confirmation-email",
            patterns = "notification.newsletter.confirmation-requested",
            schema = "notification",
            transactional = false)
    public void onConfirmationRequested(EventEnvelope event) {
        var payload = read(event);
        emails.sendNow(
                payload.email(),
                null,
                SeedTemplates.NEWSLETTER_CONFIRM,
                Map.of("link", payload.link(), "expiresInDays", days(event.occurredAt(), payload.expiresAt())));
    }

    /** The link's lifetime in whole days, rounded (the event is written a moment after the expiry is set). */
    static long days(Instant occurredAt, Instant expiresAt) {
        var fallback = ConfirmToken.VALIDITY.toDays();
        if (occurredAt == null || expiresAt == null) {
            return fallback;
        }
        var days = Math.round(Duration.between(occurredAt, expiresAt).toMinutes() / (double) MINUTES_PER_DAY);
        return days > 0 ? days : fallback;
    }

    private ConfirmationRequested read(EventEnvelope event) {
        try {
            return objectMapper.treeToValue(event.payload(), ConfirmationRequested.class);
        } catch (JsonProcessingException e) {
            // The payload holds an address and a token link: name only the event.
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
