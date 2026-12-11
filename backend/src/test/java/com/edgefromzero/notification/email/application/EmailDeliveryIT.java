package com.edgefromzero.notification.email.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.email.domain.EmailPriority;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        properties = {"management.server.port=", "platform.mail.daily-limit=3"})
@org.springframework.context.annotation.Import(EmailDeliveryIT.Fakes.class)
class EmailDeliveryIT extends PostgresTestBase {

    /** The recording fake of the {@link EmailSender} port; it fails while {@link #failing} is set. */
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

        @Bean
        @Primary
        EmailRenderer fakeRenderer() {
            return (code, variables) ->
                    new EmailRenderer.RenderedEmail("subject " + code, "<p>" + variables + "</p>", "text " + variables);
        }
    }

    @Autowired
    private EmailDeliveryService service;

    @Autowired
    private EmailSenderRound round;

    @Autowired
    private DeliveryCleanup cleanup;

    @Autowired
    private RecordingEmailSender sender;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM notification.email_deliveries");
        jdbc.update("DELETE FROM notification.daily_mail_count");
        sender.sent.clear();
        sender.failing.set(false);
    }

    private void enqueue(String to, EmailPriority priority) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        s -> service.enqueue(to, UUID.randomUUID(), "welcome", Map.of("name", "Ada"), priority));
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM notification.email_deliveries LIMIT 1", String.class);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("SELECT * FROM notification.email_deliveries LIMIT 1");
    }

    @Test
    void enqueue_withoutATransaction_isRefused() {
        assertThatThrownBy(() -> service.enqueue("a@example.test", null, "welcome", Map.of(), EmailPriority.ACCOUNT))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void runRound_pendingRow_isSentAndCounted() {
        enqueue("a@example.test", EmailPriority.NOTIFICATION);

        var sent = round.runRound();

        assertThat(sent).isEqualTo(1);
        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isEqualTo("a@example.test");
        assertThat(status()).isEqualTo("SENT");
        assertThat(row().get("attempts")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT sent FROM notification.daily_mail_count", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void runRound_rowNotDueYet_isLeftAlone() {
        enqueue("a@example.test", EmailPriority.NOTIFICATION);
        jdbc.update(
                "UPDATE notification.email_deliveries SET next_attempt_at = ?",
                Timestamp.from(Instant.now().plus(Duration.ofHours(1))));

        assertThat(round.runRound()).isZero();
        assertThat(status()).isEqualTo("PENDING");
    }

    @Test
    void runRound_failingSender_retriesAfterOneFiveAndThirtyMinutesThenFails() {
        sender.failing.set(true);
        enqueue("a@example.test", EmailPriority.NOTIFICATION);
        var expectedMinutes = List.of(1L, 5L, 30L);

        for (var minutes : expectedMinutes) {
            round.runRound();
            assertThat(status()).isEqualTo("PENDING");
            var next = ((java.sql.Timestamp) row().get("next_attempt_at")).toInstant();
            assertThat(Duration.between(Instant.now(), next))
                    .isBetween(
                            Duration.ofMinutes(minutes).minusSeconds(30),
                            Duration.ofMinutes(minutes).plusSeconds(1));
            jdbc.update(
                    "UPDATE notification.email_deliveries SET next_attempt_at = ?",
                    Timestamp.from(Instant.now().minusSeconds(1)));
        }
        round.runRound();

        assertThat(status()).isEqualTo("FAILED");
        assertThat(row().get("attempts")).isEqualTo(4);
        assertThat(row().get("last_error")).isEqualTo("SmtpFake (SMTP 451)");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.daily_mail_count", Integer.class))
                .isZero();
    }

    @Test
    void runRound_senderRecovers_failedAttemptIsSentOnTheRetry() {
        sender.failing.set(true);
        enqueue("a@example.test", EmailPriority.ACCOUNT);
        round.runRound();
        sender.failing.set(false);
        jdbc.update(
                "UPDATE notification.email_deliveries SET next_attempt_at = ?",
                Timestamp.from(Instant.now().minusSeconds(1)));

        round.runRound();

        assertThat(status()).isEqualTo("SENT");
        assertThat(row().get("attempts")).isEqualTo(2);
    }

    @Test
    void runRound_capReached_accountEmailsGoAndOthersWaitForTomorrow() {
        for (var i = 0; i < 3; i++) {
            enqueue("n" + i + "@example.test", EmailPriority.NOTIFICATION);
        }
        enqueue("late@example.test", EmailPriority.DIGEST);
        enqueue("acct@example.test", EmailPriority.ACCOUNT);

        round.runRound();

        // The account email is first and uses a slot, so only two of the other four fit under the cap of 3.
        assertThat(sender.sent).extracting(OutgoingEmail::to).startsWith("acct@example.test");
        assertThat(sender.sent).hasSize(3);
        var next = round.runRound();
        assertThat(next).isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.email_deliveries WHERE status = 'PENDING'", Integer.class))
                .isEqualTo(2);

        enqueue("acct2@example.test", EmailPriority.ACCOUNT);
        round.runRound();

        assertThat(sender.sent).extracting(OutgoingEmail::to).contains("acct2@example.test");
        assertThat(jdbc.queryForObject("SELECT sent FROM notification.daily_mail_count", Integer.class))
                .isEqualTo(4);

        // The next UTC day starts a fresh count: the waiting rows go.
        jdbc.update("UPDATE notification.daily_mail_count SET day = day - 1");
        round.runRound();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.email_deliveries WHERE status = 'PENDING'", Integer.class))
                .isZero();
    }

    @Test
    void runRound_takesRowsInPriorityOrder() {
        enqueue("news@example.test", EmailPriority.NEWSLETTER);
        enqueue("digest@example.test", EmailPriority.DIGEST);
        enqueue("note@example.test", EmailPriority.NOTIFICATION);
        enqueue("acct@example.test", EmailPriority.ACCOUNT);

        round.runRound();

        assertThat(sender.sent)
                .extracting(OutgoingEmail::to)
                .containsExactly("acct@example.test", "note@example.test", "digest@example.test");
    }

    @Test
    void runRound_rowLockedByAnotherRound_isSkipped() throws Exception {
        enqueue("a@example.test", EmailPriority.ACCOUNT);
        enqueue("b@example.test", EmailPriority.ACCOUNT);
        var locked = new ArrayList<String>();
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
            locked.add(jdbc.queryForObject(
                    "SELECT to_address FROM notification.email_deliveries ORDER BY id LIMIT 1 FOR UPDATE",
                    String.class));
            // Another thread runs a round while this transaction holds the first row.
            var thread = new Thread(round::runRound);
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).to()).isNotEqualTo(locked.get(0));
    }

    @Test
    void sendNow_sensitiveEmail_isSentAtOnceAndStoredWithoutVariables() {
        var userId = UUID.randomUUID();

        service.sendNow("a@example.test", userId, "verify-email", Map.of("link", "https://x.test/#token=secret"));

        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.get(0).html()).contains("secret");
        var stored = row();
        assertThat(stored.get("sensitive")).isEqualTo(true);
        assertThat(stored.get("variables")).isNull();
        assertThat(stored.get("status")).isEqualTo("SENT");
        assertThat(stored.get("user_id")).isEqualTo(userId);
        assertThat(jdbc.queryForObject("SELECT sent FROM notification.daily_mail_count", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void sendNow_failingSender_throwsAndStoresNothing() {
        sender.failing.set(true);

        assertThatThrownBy(() -> service.sendNow("a@example.test", null, "verify-email", Map.of("link", "x")))
                .isInstanceOf(EmailSendException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification.email_deliveries", Integer.class))
                .isZero();
    }

    @Test
    void cleanup_sentRowsOlderThanNinetyDays_areDeletedAndOthersKept() {
        enqueue("old@example.test", EmailPriority.ACCOUNT);
        enqueue("recent@example.test", EmailPriority.ACCOUNT);
        enqueue("pending@example.test", EmailPriority.ACCOUNT);
        jdbc.update(
                "UPDATE notification.email_deliveries SET status = 'SENT', sent_at = ?"
                        + " WHERE to_address = 'old@example.test'",
                Timestamp.from(Instant.now().minus(Duration.ofDays(91))));
        jdbc.update(
                "UPDATE notification.email_deliveries SET status = 'SENT', sent_at = ?"
                        + " WHERE to_address = 'recent@example.test'",
                Timestamp.from(Instant.now().minus(Duration.ofDays(89))));

        var deleted = cleanup.cleanup();

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT to_address FROM notification.email_deliveries", String.class))
                .containsExactlyInAnyOrder("recent@example.test", "pending@example.test");
    }
}
