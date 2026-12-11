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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sends the two account emails of a registration (IDN-01, ADR 0025). Both events are sensitive and carry the recipient,
 * so the email goes out at once with {@code sendNow} and only the outcome is stored. The subscribers are not
 * transactional: the inbox row is written after the send, and a failed send throws so the relay retries.
 */
@Component
public class RegistrationEmailSubscribers {

    static final String VERIFY_TEMPLATE = "ACCOUNT_VERIFY_EMAIL";
    static final String ALREADY_REGISTERED_TEMPLATE = "ACCOUNT_ALREADY_REGISTERED";
    static final String RESET_TEMPLATE = "ACCOUNT_RESET_PASSWORD";
    static final String INVITATION_TEMPLATE = "ACCOUNT_INVITATION";
    private static final long DEFAULT_RESET_MINUTES = 30;
    private static final long DEFAULT_INVITATION_DAYS = 7;
    private static final long DEFAULT_VALIDITY_HOURS = 24;

    /** The consumer's own view of {@code identity.user.verification-requested} (no import from identity). */
    record VerificationRequested(UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "VerificationRequested[userId=" + userId + "]";
        }
    }

    /** The consumer's own view of {@code identity.user.registration-repeated}. */
    record RegistrationRepeated(UUID userId, String email, String displayName) {

        @Override
        public String toString() {
            return "RegistrationRepeated[userId=" + userId + "]";
        }
    }

    /** The consumer's own view of {@code identity.user.password-reset-requested}. */
    record PasswordResetRequested(UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "PasswordResetRequested[userId=" + userId + "]";
        }
    }

    /** The consumer's own view of {@code identity.user.invited}. */
    record Invited(UUID userId, String email, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "Invited[userId=" + userId + "]";
        }
    }

    private final EmailDeliveryService emails;
    private final ObjectMapper objectMapper;
    private final String publicUrl;

    RegistrationEmailSubscribers(
            EmailDeliveryService emails,
            ObjectMapper objectMapper,
            @Value("${platform.public-url:http://localhost:5183}") String publicUrl) {
        this.emails = emails;
        this.objectMapper = objectMapper;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @EventSubscriber(
            name = "notification.registration-verification-email",
            patterns = "identity.user.verification-requested",
            schema = "notification",
            transactional = false)
    public void onVerificationRequested(EventEnvelope event) {
        var payload = read(event, VerificationRequested.class);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                VERIFY_TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "link", payload.link(),
                        "expiresInHours", validityHours(event, payload)));
    }

    @EventSubscriber(
            name = "notification.registration-repeated-email",
            patterns = "identity.user.registration-repeated",
            schema = "notification",
            transactional = false)
    public void onRegistrationRepeated(EventEnvelope event) {
        var payload = read(event, RegistrationRepeated.class);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                ALREADY_REGISTERED_TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "loginUrl", publicUrl + "/login",
                        "resetUrl", publicUrl + "/forgot-password"));
    }

    @EventSubscriber(
            name = "notification.password-reset-email",
            patterns = "identity.user.password-reset-requested",
            schema = "notification",
            transactional = false)
    public void onPasswordResetRequested(EventEnvelope event) {
        var payload = read(event, PasswordResetRequested.class);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                RESET_TEMPLATE,
                Map.of(
                        "displayName", payload.displayName(),
                        "link", payload.link(),
                        "expiresInMinutes",
                                lifetime(event, payload.expiresAt(), Duration::toMinutes, DEFAULT_RESET_MINUTES)));
    }

    @EventSubscriber(
            name = "notification.invitation-email",
            patterns = "identity.user.invited",
            schema = "notification",
            transactional = false)
    public void onInvited(EventEnvelope event) {
        var payload = read(event, Invited.class);
        emails.sendNow(
                payload.email(),
                payload.userId(),
                INVITATION_TEMPLATE,
                Map.of(
                        "link", payload.link(),
                        "expiresInDays",
                                lifetime(event, payload.expiresAt(), Duration::toDays, DEFAULT_INVITATION_DAYS)));
    }

    private static long lifetime(
            EventEnvelope event, Instant expiresAt, java.util.function.ToLongFunction<Duration> unit, long fallback) {
        if (expiresAt == null || event.occurredAt() == null) {
            return fallback;
        }
        var value = unit.applyAsLong(Duration.between(event.occurredAt(), expiresAt));
        return value > 0 ? value : fallback;
    }

    private static long validityHours(EventEnvelope event, VerificationRequested payload) {
        if (payload.expiresAt() == null || event.occurredAt() == null) {
            return DEFAULT_VALIDITY_HOURS;
        }
        var hours = Duration.between(event.occurredAt(), payload.expiresAt()).toHours();
        return hours > 0 ? hours : DEFAULT_VALIDITY_HOURS;
    }

    private <T> T read(EventEnvelope event, Class<T> type) {
        try {
            return objectMapper.treeToValue(event.payload(), type);
        } catch (JsonProcessingException e) {
            // The payload holds an address and a token link: name only the event.
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
