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

@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@Import(RegistrationEmailSubscribersIT.Fakes.class)
class RegistrationEmailSubscribersIT extends PostgresTestBase {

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
        RecordingEmailSender recordingEmailSender() {
            return new RecordingEmailSender();
        }
    }

    private static final String LINK = "https://beta.example.test/verify-email#token=SECRET-TOKEN-123";
    private static final String VERIFY = "notification.registration-verification-email";
    private static final String REPEATED = "notification.registration-repeated-email";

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

    private EventEnvelope verification() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("email", "ada@example.test")
                .put("displayName", "Ada")
                .put("link", LINK)
                .put("expiresAt", Instant.now().plusSeconds(86_400).toString());
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.verification-requested", 1, Instant.now(), "identity", payload);
    }

    private EventEnvelope repeated() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("email", "ada@example.test")
                .put("displayName", "Ada");
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.registration-repeated", 1, Instant.now(), "identity", payload);
    }

    @Test
    void verificationRequested_event_sendsTheLinkToTheAddressAndStoresNoLink() {
        events.deliverTo(VERIFY, verification());

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("ada@example.test");
        assertThat(sender.sent.get(0).text()).contains(LINK);
        var row = jdbc.queryForMap("SELECT * FROM notification.email_deliveries");
        assertThat(row.get("template_code")).isEqualTo("ACCOUNT_VERIFY_EMAIL");
        assertThat(row.get("sensitive")).isEqualTo(true);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("variables")).isNull();
        assertThat(row.toString()).doesNotContain("SECRET-TOKEN-123");
    }

    @Test
    void verificationRequested_sameEventTwice_sendsOnce() {
        var event = verification();

        events.deliverTo(VERIFY, event);
        events.deliverTo(VERIFY, event);

        assertThat(sender.sent).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void verificationRequested_failingSender_throwsAndLeavesNoInboxRowSoTheRetrySends() {
        var event = verification();
        sender.failing.set(true);

        assertThatThrownBy(() -> events.deliverTo(VERIFY, event)).isInstanceOf(EmailSendException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.inbox_events", Integer.class))
                .isZero();

        sender.failing.set(false);
        events.deliverTo(VERIFY, event);

        assertThat(sender.sent).hasSize(1);
    }

    @Test
    void registrationRepeated_event_sendsAlreadyRegisteredWithLoginAndResetLinks() {
        events.deliverTo(REPEATED, repeated());

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("ada@example.test");
        assertThat(sender.sent.get(0).text())
                .contains("https://beta.example.test/login")
                .contains("https://beta.example.test/forgot-password");
        assertThat(jdbc.queryForObject("SELECT template_code FROM notification.email_deliveries", String.class))
                .isEqualTo("ACCOUNT_ALREADY_REGISTERED");
    }

    @Test
    void registrationRepeated_sameEventTwice_sendsOnce() {
        var event = repeated();

        events.deliverTo(REPEATED, event);
        events.deliverTo(REPEATED, event);

        assertThat(sender.sent).hasSize(1);
    }

    private static final String RESET = "notification.password-reset-email";
    private static final String INVITED = "notification.invitation-email";

    private EventEnvelope reset() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("email", "ada@example.test")
                .put("displayName", "Ada")
                .put("link", "https://beta.example.test/reset-password#token=RESET-SECRET-1")
                .put("expiresAt", Instant.now().plusSeconds(1_800).toString());
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.password-reset-requested", 1, Instant.now(), "identity", payload);
    }

    private EventEnvelope invited() {
        var payload = mapper.createObjectNode()
                .put("userId", UUID.randomUUID().toString())
                .put("email", "admin@example.test")
                .put("link", "https://beta.example.test/accept-invitation#token=INVITE-SECRET-1")
                .put("expiresAt", Instant.now().plusSeconds(7 * 86_400).toString());
        return new EventEnvelope(UUID.randomUUID(), "identity.user.invited", 1, Instant.now(), "identity", payload);
    }

    @Test
    void passwordResetRequested_event_sendsTheLinkAndStoresNoLink() {
        events.deliverTo(RESET, reset());

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).text()).contains("RESET-SECRET-1");
        var row = jdbc.queryForMap("SELECT * FROM notification.email_deliveries");
        assertThat(row.get("template_code")).isEqualTo("ACCOUNT_RESET_PASSWORD");
        assertThat(row.get("sensitive")).isEqualTo(true);
        assertThat(row.toString()).doesNotContain("RESET-SECRET-1");
    }

    @Test
    void passwordResetRequested_sameEventTwice_sendsOnce() {
        var event = reset();

        events.deliverTo(RESET, event);
        events.deliverTo(RESET, event);

        assertThat(sender.sent).hasSize(1);
    }

    @Test
    void invited_event_sendsTheInvitationLink() {
        events.deliverTo(INVITED, invited());

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("admin@example.test");
        assertThat(sender.sent.get(0).text()).contains("INVITE-SECRET-1");
        assertThat(jdbc.queryForObject("SELECT template_code FROM notification.email_deliveries", String.class))
                .isEqualTo("ACCOUNT_INVITATION");
    }

    @Test
    void invited_sameEventTwice_sendsOnce() {
        var event = invited();

        events.deliverTo(INVITED, event);
        events.deliverTo(INVITED, event);

        assertThat(sender.sent).hasSize(1);
    }
}
