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
import java.sql.Timestamp;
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

/** IDN-13 slice B against PostgreSQL (skipped without Docker): the scheduled email and the erasure, once per event. */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.public-url=https://beta.example.test"})
@Import(AccountDeletionSubscribersIT.Fakes.class)
class AccountDeletionSubscribersIT extends PostgresTestBase {

    static class RecordingSender implements EmailSender {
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
        RecordingSender deletionEmailSender() {
            return new RecordingSender();
        }
    }

    private static final String SCHEDULED = "notification.deletion-scheduled-email";
    private static final String ERASE = "notification.account-deletion";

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
        jdbc.update("DELETE FROM notification.notifications");
        jdbc.update("DELETE FROM notification.inbox_events");
        sender.sent.clear();
        sender.failing.set(false);
    }

    private EventEnvelope scheduled(UUID user) {
        var payload = mapper.createObjectNode()
                .put("userId", user.toString())
                .put("email", "ada@example.test")
                .put("displayName", "Ada")
                .put("timeZone", "Europe/Berlin")
                .put("deletionDueAt", "2026-12-17T10:41:37Z")
                .put("loginUrl", "https://beta.example.test/login");
        return new EventEnvelope(
                UUID.randomUUID(), "identity.user.deletion-scheduled", 1, Instant.now(), "identity", payload);
    }

    private EventEnvelope deleted(UUID user) {
        var payload = mapper.createObjectNode().put("userId", user.toString());
        return new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
    }

    private void delivery(UUID user, String template) {
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables, sensitive,"
                        + " priority, status, attempts, next_attempt_at, created_at)"
                        + " VALUES (?, 'x@example.test', ?, ?, NULL, TRUE, 'ACCOUNT', 'SENT', 1, ?, ?)",
                UUID.randomUUID(),
                user,
                template,
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()));
    }

    private void notification(UUID user) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO notification.notifications (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " type, title, link, source_event_id) VALUES (?, ?, ?, 'system', 'system', ?, 'MENTION',"
                        + " 'You were mentioned', '/forum/t/1/a', ?)",
                UUID.randomUUID(),
                now,
                now,
                user,
                UUID.randomUUID());
    }

    private int notificationsOf(UUID user) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.notifications WHERE user_id = ?", Integer.class, user);
    }

    private int deliveriesOf(UUID user) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notification.email_deliveries WHERE user_id = ?", Integer.class, user);
    }

    @Test
    void deletionScheduled_event_sendsTheDateAndLoginLinkAndStoresNoVariables() {
        var user = UUID.randomUUID();

        events.deliverTo(SCHEDULED, scheduled(user));

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("ada@example.test");
        assertThat(sender.sent.get(0).text())
                .contains("17 December 2026, 11:41 CET", "https://beta.example.test/login");
        var row = jdbc.queryForMap("SELECT * FROM notification.email_deliveries");
        assertThat(row.get("template_code")).isEqualTo("ACCOUNT_DELETION_SCHEDULED");
        assertThat(row.get("user_id")).isEqualTo(user);
        assertThat(row.get("sensitive")).isEqualTo(true);
        assertThat(row.get("variables")).isNull();
    }

    @Test
    void deletionScheduled_sameEventTwice_sendsOneEmail() {
        var event = scheduled(UUID.randomUUID());

        events.deliverTo(SCHEDULED, event);
        events.deliverTo(SCHEDULED, event);

        assertThat(sender.sent).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void deletionScheduled_failingSender_throwsAndLeavesNoInboxRowSoTheRetrySends() {
        var event = scheduled(UUID.randomUUID());
        sender.failing.set(true);

        assertThatThrownBy(() -> events.deliverTo(SCHEDULED, event)).isInstanceOf(EmailSendException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.inbox_events", Integer.class))
                .isZero();

        sender.failing.set(false);
        events.deliverTo(SCHEDULED, event);

        assertThat(sender.sent).hasSize(1);
    }

    @Test
    void deleted_event_deletesOnlyThatAccountsDeliveriesAndNotifications() {
        var gone = UUID.randomUUID();
        var stays = UUID.randomUUID();
        delivery(gone, "ACCOUNT_VERIFY_EMAIL");
        delivery(gone, "ACCOUNT_DELETION_SCHEDULED");
        delivery(stays, "ACCOUNT_VERIFY_EMAIL");
        notification(gone);
        notification(gone);
        notification(stays);

        events.deliverTo(ERASE, deleted(gone));

        assertThat(deliveriesOf(gone)).isZero();
        assertThat(deliveriesOf(stays)).isEqualTo(1);
        assertThat(notificationsOf(gone)).isZero();
        assertThat(notificationsOf(stays)).isEqualTo(1);
    }

    @Test
    void deleted_sameEventTwice_hasNoExtraEffectAndNoError() {
        var gone = UUID.randomUUID();
        delivery(gone, "ACCOUNT_VERIFY_EMAIL");
        var event = deleted(gone);

        events.deliverTo(ERASE, event);
        delivery(
                gone,
                "ACCOUNT_VERIFY_EMAIL"); // a row written after the first delivery stays: the inbox row blocks a rerun
        events.deliverTo(ERASE, event);

        assertThat(deliveriesOf(gone)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.inbox_events WHERE subscriber = ?", Integer.class, ERASE))
                .isEqualTo(1);
    }
}
