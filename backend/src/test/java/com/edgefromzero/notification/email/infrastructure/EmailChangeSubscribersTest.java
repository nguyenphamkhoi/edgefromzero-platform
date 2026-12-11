package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.notification.email.application.EmailDeliveryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmailChangeSubscribersTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final UUID USER = UUID.fromString("0198a000-0000-7000-8000-000000000001");
    private static final String JSON = "{\"userId\":\"" + USER
            + "\",\"oldEmail\":\"old@example.test\",\"newEmail\":\"jane@example.test\",\"displayName\":\"Ada\","
            + "\"link\":\"https://beta.example.test/confirm-email-change#token=abc\","
            + "\"expiresAt\":\"2026-12-08T10:00:00Z\"}";

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final EmailDeliveryService emails = mock(EmailDeliveryService.class);
    private final EmailChangeSubscribers subscribers = new EmailChangeSubscribers(emails, mapper);

    private EventEnvelope event(String json) throws Exception {
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.email-change-requested", 1, NOW, "identity", mapper.readTree(json));
    }

    @Test
    void onRequestedConfirm_payload_sendsTheLinkToTheNewAddress() throws Exception {
        subscribers.onRequestedConfirm(event(JSON));

        verify(emails)
                .sendNow(
                        "jane@example.test",
                        USER,
                        "ACCOUNT_EMAIL_CHANGE_CONFIRM",
                        Map.of(
                                "displayName", "Ada",
                                "link", "https://beta.example.test/confirm-email-change#token=abc",
                                "newEmail", "jane@example.test"));
    }

    @Test
    void onRequestedNotice_payload_sendsAMaskedNoticeToTheOldAddress() throws Exception {
        subscribers.onRequestedNotice(event(JSON));

        verify(emails)
                .sendNow(
                        "old@example.test",
                        USER,
                        "ACCOUNT_EMAIL_CHANGE_NOTICE",
                        Map.of("displayName", "Ada", "newEmailMasked", "j***@example.test"));
    }

    @Test
    void mask_address_keepsTheFirstLetterAndTheDomain() {
        assertThat(EmailChangeSubscribers.mask("jane@example.com")).isEqualTo("j***@example.com");
    }

    @Test
    void onRequestedConfirm_unreadablePayload_failsWithoutLeakingTheAddress() throws Exception {
        var event = event("{\"userId\":\"not-a-uuid\",\"newEmail\":\"jane@example.test\"}");

        assertThatThrownBy(() -> subscribers.onRequestedConfirm(event))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("jane@example.test");
    }
}
