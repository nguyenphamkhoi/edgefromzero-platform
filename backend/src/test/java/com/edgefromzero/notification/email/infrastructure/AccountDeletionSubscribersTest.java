package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.notification.digest.application.DigestErasure;
import com.edgefromzero.notification.email.application.EmailDeliveryErasure;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.inapp.application.NotificationErasure;
import com.edgefromzero.notification.newsletter.application.NewsletterErasure;
import com.edgefromzero.notification.preference.application.PreferenceErasure;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountDeletionSubscribersTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID USER = UUID.fromString("0198a000-0000-7000-8000-000000000001");

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final EmailDeliveryService emails = mock(EmailDeliveryService.class);
    private final EmailDeliveryErasure erasure = mock(EmailDeliveryErasure.class);
    private final NotificationErasure notificationErasure = mock(NotificationErasure.class);
    private final PreferenceErasure preferenceErasure = mock(PreferenceErasure.class);
    private final NewsletterErasure newsletterErasure = mock(NewsletterErasure.class);
    private final DigestErasure digestErasure = mock(DigestErasure.class);
    private final AccountDeletionSubscribers subscribers = new AccountDeletionSubscribers(
            emails, erasure, notificationErasure, preferenceErasure, newsletterErasure, digestErasure, mapper);

    private EventEnvelope scheduled(String timeZone) throws Exception {
        var json = "{\"userId\":\"" + USER + "\",\"email\":\"ada@example.test\",\"displayName\":\"Ada\","
                + "\"timeZone\":" + (timeZone == null ? "null" : "\"" + timeZone + "\"") + ","
                + "\"deletionDueAt\":\"2026-12-17T10:41:37.852042Z\",\"loginUrl\":\"https://beta.example.test/login\"}";
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.deletion-scheduled", 1, NOW, "identity", mapper.readTree(json));
    }

    @Test
    void onDeletionScheduled_payload_sendsTheTemplateWithTheDateInTheMembersZone() throws Exception {
        subscribers.onDeletionScheduled(scheduled("Europe/Berlin"));

        verify(emails)
                .sendNow(
                        "ada@example.test",
                        USER,
                        "ACCOUNT_DELETION_SCHEDULED",
                        Map.of(
                                "displayName", "Ada",
                                "deletionDate", "17 December 2026, 11:41 CET",
                                "loginUrl", "https://beta.example.test/login"));
    }

    @Test
    void onDeletionScheduled_missingOrUnknownZone_isFormattedInUtc() throws Exception {
        subscribers.onDeletionScheduled(scheduled(null));
        subscribers.onDeletionScheduled(scheduled("Mars/Olympus"));

        verify(emails, org.mockito.Mockito.times(2))
                .sendNow(
                        eq("ada@example.test"),
                        eq(USER),
                        eq("ACCOUNT_DELETION_SCHEDULED"),
                        eq(Map.of(
                                "displayName", "Ada",
                                "deletionDate", "17 December 2026, 10:41 Z",
                                "loginUrl", "https://beta.example.test/login")));
    }

    @Test
    void onDeletionScheduled_sendFails_exceptionReachesTheRelay() throws Exception {
        doThrow(new EmailSendException("SmtpFake (SMTP 451)", null))
                .when(emails)
                .sendNow(any(), eq(USER), any(), any());

        assertThatThrownBy(() -> subscribers.onDeletionScheduled(scheduled(null)))
                .isInstanceOf(EmailSendException.class);
    }

    @Test
    void onDeletionScheduled_unreadablePayload_failsWithoutTheAddressInTheMessage() throws Exception {
        var bad = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.deletion-scheduled",
                1,
                NOW,
                "identity",
                mapper.readTree("{\"userId\":\"x\",\"email\":\"ada@example.test\"}"));

        assertThatThrownBy(() -> subscribers.onDeletionScheduled(bad))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("ada@example.test");
    }

    @Test
    void onDeleted_event_erasesTheDeliveriesAndNotificationsOfThatAccount() throws Exception {
        var event = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.deleted",
                1,
                NOW,
                "identity",
                mapper.readTree("{\"userId\":\"" + USER + "\"}"));

        subscribers.onDeleted(event);

        verify(erasure).eraseOf(USER);
        verify(notificationErasure).eraseOf(USER);
        verify(preferenceErasure).eraseOf(USER);
        verify(newsletterErasure).eraseOf(USER);
        verify(digestErasure).eraseOf(USER);
        assertThat(AccountDeletionSubscribers.format(NOW, "UTC")).isEqualTo("10 December 2026, 10:00 UTC");
    }
}
