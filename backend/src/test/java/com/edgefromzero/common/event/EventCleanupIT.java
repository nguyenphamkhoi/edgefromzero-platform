package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class EventCleanupIT extends PostgresTestBase {

    @Autowired
    private EventCleanup cleanup;

    @Autowired
    private AuditRecorder audit;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID outboxRow(String status, Instant publishedAt) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO journal.outbox_events (id, event_type, event_version, payload, sensitive, status, attempts,"
                        + " next_attempt_at, created_at, published_at) VALUES (?, 'x.y.z', 1, '{}', FALSE, ?, 0, ?,"
                        + " ?, ?)",
                id,
                status,
                java.sql.Timestamp.from(Instant.now()),
                java.sql.Timestamp.from(Instant.now()),
                publishedAt == null ? null : java.sql.Timestamp.from(publishedAt));
        return id;
    }

    private boolean exists(String table, String column, UUID id) {
        return jdbc.queryForObject(
                        "SELECT count(*) FROM journal." + table + " WHERE " + column + " = ?", Integer.class, id)
                > 0;
    }

    @Test
    void cleanup_oldPublishedOutboxRows_areDeletedAndTheOthersKept() {
        var oldPublished = outboxRow("PUBLISHED", Instant.now().minus(8, ChronoUnit.DAYS));
        var recentPublished = outboxRow("PUBLISHED", Instant.now().minus(6, ChronoUnit.DAYS));
        var pending = outboxRow("PENDING", null);

        cleanup.cleanup("journal");

        assertThat(exists("outbox_events", "id", oldPublished)).isFalse();
        assertThat(exists("outbox_events", "id", recentPublished)).isTrue();
        assertThat(exists("outbox_events", "id", pending)).isTrue();
    }

    @Test
    void cleanup_oldInboxRows_areDeleted() {
        var old = UUID.randomUUID();
        var recent = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO journal.inbox_events (event_id, subscriber, processed_at) VALUES (?, 's', ?)",
                old,
                java.sql.Timestamp.from(Instant.now().minus(31, ChronoUnit.DAYS)));
        jdbc.update(
                "INSERT INTO journal.inbox_events (event_id, subscriber, processed_at) VALUES (?, 's', ?)",
                recent,
                java.sql.Timestamp.from(Instant.now().minus(29, ChronoUnit.DAYS)));

        cleanup.cleanup("journal");

        assertThat(exists("inbox_events", "event_id", old)).isFalse();
        assertThat(exists("inbox_events", "event_id", recent)).isTrue();
    }

    @Test
    void record_inTransaction_publishesTheAuditEventOfTheModule() {
        var actor = UUID.randomUUID();
        var entry = new AuditEntry(
                actor,
                "admin1",
                "user.banned",
                "user",
                "u-1",
                null,
                Map.of("status", "ACTIVE"),
                Map.of("status", "BANNED"),
                Instant.parse("2026-12-06T10:00:00Z"));

        var id = new TransactionTemplate(transactionManager).execute(s -> audit.record("identity", entry));

        var row = jdbc.queryForMap(
                "SELECT event_type, event_version, payload::text AS payload, sensitive FROM identity.outbox_events"
                        + " WHERE id = ?",
                id);
        assertThat(row.get("event_type")).isEqualTo("identity.audit.recorded");
        assertThat(row.get("event_version")).isEqualTo(1);
        assertThat(row.get("sensitive")).isEqualTo(false);
        assertThat((String) row.get("payload"))
                .contains("\"actorLabel\": \"admin1\"", "\"action\": \"user.banned\"", "\"targetId\": \"u-1\"");
    }

    @Test
    void record_withoutTransaction_fails() {
        var entry = new AuditEntry(null, "system", "post.published", "post", "p", null, null, null, Instant.now());

        assertThatThrownBy(() -> audit.record("content", entry)).isInstanceOf(IllegalTransactionStateException.class);
    }
}
