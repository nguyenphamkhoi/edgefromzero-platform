package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.notification.email.application.EmailSendException;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** IDN-12 slice B1 against PostgreSQL (skipped without Docker): the export-ready email, once per event. */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@Import(ExportReadyEmailSubscriberIT.Fakes.class)
class ExportReadyEmailSubscriberIT extends PostgresTestBase {

    static class RecordingEmailSender implements EmailSender {
        final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();
        final AtomicBoolean failing = new AtomicBoolean();

        @Override
        public void send(OutgoingEmail email) {
            if (failing.get()) {
                throw new EmailSendException("SmtpFake (SMTP 451)", null);
            }
            sent.add(email);
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        RecordingEmailSender exportReadyEmailSender() {
            return new RecordingEmailSender();
        }
    }

    private static final String LINK = "https://beta.example.test/account/export#token=EXPORT-SECRET-1";
    private static final String SUBSCRIBER = "notification.export-ready-email";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private RecordingEmailSender sender;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification.email_deliveries");
        jdbc.update("DELETE FROM notification.inbox_events");
        sender.sent.clear();
        sender.failing.set(false);
    }

    private EventEnvelope ready() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("email", "ada@example.test")
                .put("displayName", "Ada")
                .put("link", LINK)
                .put("expiresAt", Instant.now().plusSeconds(86_400).toString());
        return new EventEnvelope(UUID.randomUUID(), "identity.export.ready", 1, Instant.now(), "identity", payload);
    }

    @Test
    void exportReady_event_sendsTheLinkAndStoresNoLink() {
        events.deliverTo(SUBSCRIBER, ready());

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("ada@example.test");
        assertThat(sender.sent.get(0).text()).contains(LINK);
        var row = jdbc.queryForMap("SELECT * FROM notification.email_deliveries");
        assertThat(row.get("template_code")).isEqualTo("ACCOUNT_EXPORT_READY");
        assertThat(row.get("sensitive")).isEqualTo(true);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("variables")).isNull();
        assertThat(row.toString()).doesNotContain("EXPORT-SECRET-1");
    }

    @Test
    void exportReady_sameEventTwice_sendsOneEmail() {
        var event = ready();

        events.deliverTo(SUBSCRIBER, event);
        events.deliverTo(SUBSCRIBER, event);

        assertThat(sender.sent).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void exportReady_failingSender_throwsAndLeavesNoInboxRowSoTheRetrySends() {
        var event = ready();
        sender.failing.set(true);

        assertThatThrownBy(() -> events.deliverTo(SUBSCRIBER, event)).isInstanceOf(EmailSendException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.inbox_events", Integer.class))
                .isZero();

        sender.failing.set(false);
        events.deliverTo(SUBSCRIBER, event);

        assertThat(sender.sent).hasSize(1);
    }
}
