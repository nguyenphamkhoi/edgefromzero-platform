package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class OutboxPublisherIT extends PostgresTestBase {

    private static final List<String> SCHEMAS =
            List.of("identity", "content", "forum", "journal", "notification", "admin");

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private EventRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void startup_createsTheEventTablesInEverySchema() {
        for (var schema : SCHEMAS) {
            var tables = jdbc.queryForList(
                    "SELECT table_name FROM information_schema.tables WHERE table_schema = ?", String.class, schema);

            assertThat(tables)
                    .contains(
                            "outbox_events", "inbox_events", "event_dead_letters", "shedlock", "flyway_schema_history");
        }
    }

    @Test
    void publish_inTransaction_writesAPendingRow() {
        var id = new TransactionTemplate(transactionManager)
                .execute(s -> publisher.publish("forum", "forum.reply.created", 1, Map.of("replyId", "r1")));

        var row = jdbc.queryForMap(
                "SELECT event_type, event_version, payload::text AS payload, sensitive, status, attempts"
                        + " FROM forum.outbox_events WHERE id = ?",
                id);
        assertThat(row.get("event_type")).isEqualTo("forum.reply.created");
        assertThat(row.get("event_version")).isEqualTo(1);
        assertThat((String) row.get("payload")).contains("replyId");
        assertThat(row.get("sensitive")).isEqualTo(false);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("attempts")).isEqualTo(0);
    }

    @Test
    void publishSensitive_marksTheRowSensitive() {
        var id = new TransactionTemplate(transactionManager)
                .execute(s ->
                        publisher.publishSensitive("identity", "identity.user.password-reset-requested", 1, Map.of()));

        var sensitive =
                jdbc.queryForObject("SELECT sensitive FROM identity.outbox_events WHERE id = ?", Boolean.class, id);
        assertThat(sensitive).isTrue();
    }

    @Test
    void publish_rolledBackTransaction_leavesNoRow() {
        var ids = new java.util.concurrent.atomic.AtomicReference<java.util.UUID>();

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
                    ids.set(publisher.publish("content", "content.post.published", 1, Map.of()));
                    throw new IllegalStateException("business failure");
                }))
                .isInstanceOf(IllegalStateException.class);

        var count = jdbc.queryForObject(
                "SELECT count(*) FROM content.outbox_events WHERE id = ?", Integer.class, ids.get());
        assertThat(count).isZero();
    }

    @Test
    void publish_withoutTransaction_fails() {
        assertThatThrownBy(() -> publisher.publish("forum", "forum.reply.created", 1, Map.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void publish_unknownSchema_isRejected() {
        assertThatThrownBy(() -> new TransactionTemplate(transactionManager)
                        .execute(s -> publisher.publish("public", "x.y.z", 1, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void runRound_eventWithoutSubscriber_becomesPublished() {
        var id = new TransactionTemplate(transactionManager)
                .execute(s -> publisher.publish("notification", "notification.nobody.listens", 1, Map.of()));

        relay.runRound("notification");

        var status =
                jdbc.queryForObject("SELECT status FROM notification.outbox_events WHERE id = ?", String.class, id);
        assertThat(status).isEqualTo("PUBLISHED");
    }
}
