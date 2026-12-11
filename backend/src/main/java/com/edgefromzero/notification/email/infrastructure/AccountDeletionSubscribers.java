package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.digest.application.DigestErasure;
import com.edgefromzero.notification.email.application.EmailDeliveryErasure;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.inapp.application.NotificationErasure;
import com.edgefromzero.notification.newsletter.application.NewsletterErasure;
import com.edgefromzero.notification.preference.application.PreferenceErasure;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The two reactions to an account deletion (IDN-13, ADR 0025). {@code identity.user.deletion-scheduled} is sensitive and
 * carries the recipient, so its email goes out at once with {@code sendNow} (not transactional: the inbox row is written
 * after the send, and a failed send throws so the relay retries). {@code identity.user.deleted} carries only the id: the
 * subscriber deletes the account's email deliveries, Notifications (NTF-01), preferences and unsubscribe tokens (NTF-04)
 * the Subscriber rows linked to it (NTF-06) and the digest setting and runs (NTF-05; Phase 2 plan decision 33) in one transaction with its inbox row, so a duplicate delivery does nothing more.
 */
@Component
public class AccountDeletionSubscribers {

    static final String SCHEDULED_TEMPLATE = "ACCOUNT_DELETION_SCHEDULED";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm z", Locale.ENGLISH);

    /** The consumer's own view of {@code identity.user.deletion-scheduled}; {@code timeZone} may be null (UTC). */
    record DeletionScheduled(
            UUID userId, String email, String displayName, String timeZone, Instant deletionDueAt, String loginUrl) {

        @Override
        public String toString() {
            return "DeletionScheduled[userId=" + userId + "]";
        }
    }

    /** The consumer's own view of {@code identity.user.deleted}. */
    record Deleted(UUID userId) {}

    private final EmailDeliveryService emails;
    private final EmailDeliveryErasure erasure;
    private final NotificationErasure notificationErasure;
    private final PreferenceErasure preferenceErasure;
    private final NewsletterErasure newsletterErasure;
    private final DigestErasure digestErasure;
    private final ObjectMapper objectMapper;

    AccountDeletionSubscribers(
            EmailDeliveryService emails,
            EmailDeliveryErasure erasure,
            NotificationErasure notificationErasure,
            PreferenceErasure preferenceErasure,
            NewsletterErasure newsletterErasure,
            DigestErasure digestErasure,
            ObjectMapper objectMapper) {
        this.emails = emails;
        this.erasure = erasure;
        this.notificationErasure = notificationErasure;
        this.preferenceErasure = preferenceErasure;
        this.newsletterErasure = newsletterErasure;
        this.digestErasure = digestErasure;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(
            name = "notification.deletion-scheduled-email",
            patterns = "identity.user.deletion-scheduled",
            schema = "notification",
            transactional = false)
    public void onDeletionScheduled(EventEnvelope event) {
        var payload = read(event, DeletionScheduled.class);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                SCHEDULED_TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "deletionDate", format(payload.deletionDueAt(), payload.timeZone()),
                        "loginUrl", payload.loginUrl()));
    }

    @EventSubscriber(
            name = "notification.account-deletion",
            patterns = "identity.user.deleted",
            schema = "notification")
    public void onDeleted(EventEnvelope event) {
        var userId = read(event, Deleted.class).userId();
        erasure.eraseOf(userId);
        notificationErasure.eraseOf(userId);
        preferenceErasure.eraseOf(userId);
        newsletterErasure.eraseOf(userId);
        digestErasure.eraseOf(userId);
    }

    /** {@code 17 December 2026, 11:41 CET} in the member's zone; an unknown or missing zone is UTC. */
    static String format(Instant instant, String timeZone) {
        return DATE.format(instant.atZone(zone(timeZone)));
    }

    private static ZoneId zone(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timeZone);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }

    private <T> T read(EventEnvelope event, Class<T> type) {
        try {
            return objectMapper.treeToValue(event.payload(), type);
        } catch (JsonProcessingException e) {
            // The payload may hold an address: name only the event.
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
