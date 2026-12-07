package com.edgefromzero.notification.email.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Sends the two emails of an email-change request (IDN-07, ADR 0025): the confirm link to the new address and a notice
 * to the old one. Each email has its own subscriber and so its own inbox row: a failed second send retries only the
 * second email, and a duplicate delivery sends nothing twice. The event is sensitive and carries both addresses, so both
 * go out at once with {@code sendNow} and only the outcome is stored.
 */
@Component
public class EmailChangeSubscribers {

    static final String CONFIRM_TEMPLATE = "ACCOUNT_EMAIL_CHANGE_CONFIRM";
    static final String NOTICE_TEMPLATE = "ACCOUNT_EMAIL_CHANGE_NOTICE";

    /** The consumer's own view of {@code identity.user.email-change-requested}. */
    record EmailChangeRequested(
            UUID userId, String oldEmail, String newEmail, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "EmailChangeRequested[userId=" + userId + "]";
        }
    }

    private final EmailDeliveryService emails;
    private final ObjectMapper objectMapper;

    EmailChangeSubscribers(EmailDeliveryService emails, ObjectMapper objectMapper) {
        this.emails = emails;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(
            name = "notification.email-change-confirm-email",
            patterns = "identity.user.email-change-requested",
            schema = "notification",
            transactional = false)
    public void onRequestedConfirm(EventEnvelope event) {
        var payload = read(event);
        emails.sendNow(
                payload.newEmail(),
                payload.userId(),
                CONFIRM_TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "link", payload.link(),
                        "newEmail", payload.newEmail()));
    }

    @EventSubscriber(
            name = "notification.email-change-notice-email",
            patterns = "identity.user.email-change-requested",
            schema = "notification",
            transactional = false)
    public void onRequestedNotice(EventEnvelope event) {
        var payload = read(event);
        emails.sendNow(
                payload.oldEmail(),
                payload.userId(),
                NOTICE_TEMPLATE,
                Map.of("displayName", payload.displayName(), "newEmailMasked", mask(payload.newEmail())));
    }

    /** {@code jane@example.com} becomes {@code j***@example.com}. */
    static String mask(String email) {
        var at = email.indexOf('@');
        if (at < 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    private EmailChangeRequested read(EventEnvelope event) {
        try {
            return objectMapper.treeToValue(event.payload(), EmailChangeRequested.class);
        } catch (JsonProcessingException e) {
            // The payload holds addresses and a token link: name only the event.
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
