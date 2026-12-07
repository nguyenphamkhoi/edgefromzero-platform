package com.edgefromzero.admin.auditlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.auditlog.application.AuditRetention;
import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** ADM-02 against PostgreSQL (skipped without Docker): subscriber, inbox, unique event id, retention. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@Import(InProcessEvents.class)
class AuditLogIT extends PostgresTestBase {

    private static final String SUBSCRIBER = "admin.audit-log";

    private static final String PAYLOAD =
            "{\"actorLabel\":\"root\",\"action\":\"post.published\",\"targetType\":\"post\",\"targetId\":\"7\","
                    + "\"before\":{\"password\":\"p\",\"a\":1},\"after\":{\"a\":2}}";

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AuditRetention retention;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM admin.audit_log");
    }

    private EventEnvelope envelope(UUID id, Instant at, String payload) throws Exception {
        return new EventEnvelope(id, "forum.audit.recorded", 1, at, "forum", mapper.readTree(payload));
    }

    @Test
    void subscriber_insertsRowWithoutSecretKeys() throws Exception {
        var id = UUID.randomUUID();

        events.deliverTo(SUBSCRIBER, envelope(id, Instant.now(), PAYLOAD));

        var before =
                jdbc.queryForObject("SELECT before::text FROM admin.audit_log WHERE event_id = ?", String.class, id);
        assertThat(before).contains("\"a\": 1").doesNotContain("password");
        assertThat(jdbc.queryForObject("SELECT module FROM admin.audit_log WHERE event_id = ?", String.class, id))
                .isEqualTo("forum");
    }

    @Test
    void subscriber_duplicateDeliveryAndInboxCleared_insertsOnce() throws Exception {
        var e = envelope(UUID.randomUUID(), Instant.now(), PAYLOAD);

        events.deliverTo(SUBSCRIBER, e);
        events.deliverTo(SUBSCRIBER, e);
        jdbc.update("DELETE FROM admin.inbox_events WHERE event_id = ?", e.eventId());
        events.deliverTo(SUBSCRIBER, e); // past the inbox's 30 days: the unique event_id makes it a no-op

        assertThat(jdbc.queryForObject("SELECT count(*) FROM admin.audit_log", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void subscriber_contractBroken_throwsIllegalArgument() throws Exception {
        var e = envelope(UUID.randomUUID(), Instant.now(), "{\"targetType\":\"post\",\"targetId\":\"7\"}");

        assertThatThrownBy(() -> events.deliverTo(SUBSCRIBER, e)).isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM admin.audit_log", Integer.class))
                .isZero();
    }

    @Test
    void retention_deletesRowsOlderThanTwoYears() throws Exception {
        events.deliverTo(
                SUBSCRIBER, envelope(UUID.randomUUID(), Instant.now().minusSeconds(3L * 365 * 86400), PAYLOAD));
        events.deliverTo(SUBSCRIBER, envelope(UUID.randomUUID(), Instant.now(), PAYLOAD));

        var deleted = retention.purge();

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM admin.audit_log", Integer.class))
                .isEqualTo(1);
    }
}
