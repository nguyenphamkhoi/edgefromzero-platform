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

class ExportReadyEmailSubscriberTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID USER = UUID.fromString("0198a000-0000-7000-8000-000000000001");
    private static final String JSON = "{\"userId\":\"" + USER
            + "\",\"email\":\"ada@example.test\",\"displayName\":\"Ada\","
            + "\"link\":\"https://beta.example.test/account/export#token=abc\",\"expiresAt\":\"2026-12-11T10:00:00Z\"}";

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final EmailDeliveryService emails = mock(EmailDeliveryService.class);
    private final ExportReadyEmailSubscriber subscriber = new ExportReadyEmailSubscriber(emails, mapper);

    private EventEnvelope event() throws Exception {
        return new EventEnvelope(UUID.randomUUID(), "identity.export.ready", 1, NOW, "identity", mapper.readTree(JSON));
    }

    @Test
    void onExportReady_payload_sendsTheExportTemplateWithLinkAndHours() throws Exception {
        subscriber.onExportReady(event());

        verify(emails)
                .sendNow(
                        "ada@example.test",
                        USER,
                        "ACCOUNT_EXPORT_READY",
                        Map.of(
                                "displayName", "Ada",
                                "link", "https://beta.example.test/account/export#token=abc",
                                "expiresInHours", 24L));
    }

    @Test
    void onExportReady_sendFails_exceptionReachesTheRelay() throws Exception {
        doThrow(new EmailSendException("SmtpFake (SMTP 451)", null))
                .when(emails)
                .sendNow(any(), eq(USER), any(), any());

        assertThatThrownBy(() -> subscriber.onExportReady(event())).isInstanceOf(EmailSendException.class);
    }

    @Test
    void onExportReady_unreadablePayload_failsWithoutTheLinkInTheMessage() throws Exception {
        var bad = new EventEnvelope(
                UUID.randomUUID(), "identity.export.ready", 1, NOW, "identity", mapper.readTree("{\"userId\":\"x\"}"));

        assertThatThrownBy(() -> subscriber.onExportReady(bad))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("token");
    }
}
