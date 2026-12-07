package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.application.EmailSendException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RegistrationEmailSubscribersTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final UUID USER = UUID.fromString("0198a000-0000-7000-8000-000000000001");
    private static final String VERIFY_JSON = "{\"userId\":\"" + USER
            + "\",\"email\":\"ada@example.test\",\"displayName\":\"Ada\","
            + "\"link\":\"https://beta.example.test/verify-email#token=abc\",\"expiresAt\":\"2026-12-08T10:00:00Z\"}";

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final EmailDeliveryService emails = mock(EmailDeliveryService.class);
    private final RegistrationEmailSubscribers subscribers =
            new RegistrationEmailSubscribers(emails, mapper, "https://beta.example.test/");

    private EventEnvelope event(String type, String json) throws Exception {
        return new EventEnvelope(UUID.randomUUID(), type, 1, NOW, "identity", mapper.readTree(json));
    }

    @Test
    void onVerificationRequested_payload_sendsVerifyTemplateWithLinkAndHours() throws Exception {
        subscribers.onVerificationRequested(event("identity.user.verification-requested", VERIFY_JSON));

        verify(emails)
                .sendNow(
                        "ada@example.test",
                        USER,
                        "ACCOUNT_VERIFY_EMAIL",
                        Map.of(
                                "displayName", "Ada",
                                "link", "https://beta.example.test/verify-email#token=abc",
                                "expiresInHours", 24L));
    }

    @Test
    void onRegistrationRepeated_payload_sendsAlreadyRegisteredTemplateWithLoginAndResetUrls() throws Exception {
        var json = "{\"userId\":\"" + USER + "\",\"email\":\"ada@example.test\",\"displayName\":\"Ada\"}";

        subscribers.onRegistrationRepeated(event("identity.user.registration-repeated", json));

        verify(emails)
                .sendNow(
                        "ada@example.test",
                        USER,
                        "ACCOUNT_ALREADY_REGISTERED",
                        Map.of(
                                "displayName", "Ada",
                                "loginUrl", "https://beta.example.test/login",
                                "resetUrl", "https://beta.example.test/forgot-password"));
    }

    @Test
    void onVerificationRequested_sendFails_exceptionReachesTheRelay() throws Exception {
        doThrow(new EmailSendException("SmtpFake (SMTP 451)", null))
                .when(emails)
                .sendNow(any(), any(), eq("ACCOUNT_VERIFY_EMAIL"), any());
        var event = event("identity.user.verification-requested", VERIFY_JSON);

        assertThatThrownBy(() -> subscribers.onVerificationRequested(event)).isInstanceOf(EmailSendException.class);
    }

    @Test
    void onVerificationRequested_unreadablePayload_failsWithoutLeakingTheAddress() throws Exception {
        var event = event(
                "identity.user.verification-requested", "{\"userId\":\"not-a-uuid\",\"email\":\"ada@example.test\"}");

        assertThatThrownBy(() -> subscribers.onVerificationRequested(event))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("ada@example.test");
    }

    @Test
    void onPasswordResetRequested_payload_sendsResetTemplateWithLinkAndMinutes() throws Exception {
        var json = "{\"userId\":\"" + USER
                + "\",\"email\":\"ada@example.test\",\"displayName\":\"Ada\","
                + "\"link\":\"https://beta.example.test/reset-password#token=abc\",\"expiresAt\":\"2026-12-07T10:30:00Z\"}";

        subscribers.onPasswordResetRequested(event("identity.user.password-reset-requested", json));

        verify(emails)
                .sendNow(
                        "ada@example.test",
                        USER,
                        "ACCOUNT_RESET_PASSWORD",
                        Map.of(
                                "displayName", "Ada",
                                "link", "https://beta.example.test/reset-password#token=abc",
                                "expiresInMinutes", 30L));
    }

    @Test
    void onInvited_payload_sendsInvitationTemplateWithLinkAndDays() throws Exception {
        var json = "{\"userId\":\"" + USER
                + "\",\"email\":\"admin@example.test\","
                + "\"link\":\"https://beta.example.test/accept-invitation#token=abc\",\"expiresAt\":\"2026-12-14T10:00:00Z\"}";

        subscribers.onInvited(event("identity.user.invited", json));

        verify(emails)
                .sendNow(
                        "admin@example.test",
                        USER,
                        "ACCOUNT_INVITATION",
                        Map.of("link", "https://beta.example.test/accept-invitation#token=abc", "expiresInDays", 7L));
    }

    @Test
    void onInvited_unreadablePayload_failsWithoutLeakingTheAddress() throws Exception {
        var event = event("identity.user.invited", "{\"userId\":\"not-a-uuid\",\"email\":\"ada@example.test\"}");

        assertThatThrownBy(() -> subscribers.onInvited(event))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("ada@example.test");
    }
}
