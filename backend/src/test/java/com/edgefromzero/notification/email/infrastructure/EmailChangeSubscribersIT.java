package com.edgefromzero.notification.email.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.notification.email.application.EmailSender;
import com.edgefromzero.notification.email.application.OutgoingEmail;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** IDN-07 slice B against PostgreSQL (skipped without Docker): two emails, once each, no link stored. */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@Import(EmailChangeSubscribersIT.Fakes.class)
class EmailChangeSubscribersIT extends PostgresTestBase {

    static class RecordingSender implements EmailSender {
        final List<OutgoingEmail> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(OutgoingEmail email) {
            sent.add(email);
        }
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        RecordingSender changeEmailSender() {
            return new RecordingSender();
        }
    }

    private static final String CONFIRM = "notification.email-change-confirm-email";
    private static final String NOTICE = "notification.email-change-notice-email";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private RecordingSender sender;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification.email_deliveries");
        jdbc.update("DELETE FROM notification.inbox_events");
        sender.sent.clear();
    }

    private EventEnvelope requested() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("oldEmail", "old@example.test")
                .put("newEmail", "jane@example.test")
                .put("displayName", "Ada")
                .put("link", "https://beta.example.test/confirm-email-change#token=CHANGE-SECRET-1")
                .put("expiresAt", Instant.now().plusSeconds(86_400).toString());
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.email-change-requested", 1, Instant.now(), "identity", payload);
    }

    @Test
    void emailChangeRequested_sameEventDeliveredTwice_sendsTheConfirmAndTheNoticeOnceEach() {
        var event = requested();

        events.deliverTo(CONFIRM, event);
        events.deliverTo(NOTICE, event);
        events.deliverTo(CONFIRM, event);
        events.deliverTo(NOTICE, event);

        assertThat(sender.sent).hasSize(2);
        var confirm = sender.sent.stream()
                .filter(m -> m.to().equals("jane@example.test"))
                .findFirst()
                .orElseThrow();
        assertThat(confirm.text()).contains("CHANGE-SECRET-1");
        var notice = sender.sent.stream()
                .filter(m -> m.to().equals("old@example.test"))
                .findFirst()
                .orElseThrow();
        assertThat(notice.text()).contains("j***@example.test").doesNotContain("CHANGE-SECRET-1");
        assertThat(jdbc.queryForList("SELECT variables FROM notification.email_deliveries")
                        .toString())
                .doesNotContain("CHANGE-SECRET-1");
    }
}
