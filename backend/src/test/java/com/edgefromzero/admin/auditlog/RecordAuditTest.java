package com.edgefromzero.admin.auditlog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.admin.auditlog.application.RecordAudit;
import com.edgefromzero.common.event.EventEnvelope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RecordAuditTest {

    private static final Instant WHEN = Instant.parse("2026-12-07T10:00:00Z");
    private final ObjectMapper mapper = new ObjectMapper();
    private FakeAuditLogStore store;
    private RecordAudit recordAudit;

    @BeforeEach
    void setUp() {
        store = new FakeAuditLogStore();
        recordAudit = new RecordAudit(store);
    }

    private EventEnvelope event(UUID id, String type, String payload) throws Exception {
        return new EventEnvelope(id, type, 1, WHEN, "identity", mapper.readTree(payload));
    }

    @Test
    void record_validEnvelope_insertsOneRowWithModuleFromType() throws Exception {
        var actor = UUID.randomUUID();
        var id = UUID.randomUUID();

        recordAudit.record(event(
                id,
                "identity.audit.recorded",
                "{\"actorId\":\"" + actor + "\",\"actorLabel\":\"root\",\"action\":\"user.roles-changed\","
                        + "\"targetType\":\"user\",\"targetId\":\"42\",\"ip\":\"203.0.113.9\","
                        + "\"before\":{\"roles\":[\"MEMBER\"]},\"after\":{\"roles\":[\"ADMIN\"]},"
                        + "\"occurredAt\":\"2026-12-07T09:59:00Z\"}"));

        assertThat(store.rows).singleElement().satisfies(r -> {
            assertThat(r.eventId()).isEqualTo(id);
            assertThat(r.module()).isEqualTo("identity");
            assertThat(r.actorId()).isEqualTo(actor);
            assertThat(r.actorLabel()).isEqualTo("root");
            assertThat(r.action()).isEqualTo("user.roles-changed");
            assertThat(r.targetId()).isEqualTo("42");
            assertThat(r.ip()).isEqualTo("203.0.113.9");
            assertThat(r.before()).isEqualTo("{\"roles\":[\"MEMBER\"]}");
            assertThat(r.occurredAt()).isEqualTo(Instant.parse("2026-12-07T09:59:00Z"));
        });
    }

    @Test
    void record_sameEventTwice_insertsOnce() throws Exception {
        var e = event(
                UUID.randomUUID(),
                "forum.audit.recorded",
                "{\"action\":\"a.b\",\"targetType\":\"t\",\"targetId\":\"1\"}");

        recordAudit.record(e);
        recordAudit.record(e);

        assertThat(store.rows).hasSize(1);
        assertThat(store.rows.get(0).actorLabel()).isEqualTo("system");
        assertThat(store.rows.get(0).occurredAt()).isEqualTo(WHEN);
    }

    @Test
    void record_secretKeysInBeforeAndAfter_areDropped() throws Exception {
        recordAudit.record(event(
                UUID.randomUUID(),
                "identity.audit.recorded",
                "{\"action\":\"a.b\",\"targetType\":\"t\",\"targetId\":\"1\","
                        + "\"before\":{\"password\":\"p\",\"n\":1},\"after\":{\"x\":{\"token\":\"t\",\"y\":2}}}"));

        assertThat(store.rows.get(0).before()).isEqualTo("{\"n\":1}");
        assertThat(store.rows.get(0).after()).isEqualTo("{\"x\":{\"y\":2}}");
    }

    @Test
    void record_missingActionTargetTypeOrTargetId_throwsIllegalArgument() {
        for (var payload : new String[] {
            "{\"targetType\":\"t\",\"targetId\":\"1\"}",
            "{\"action\":\"a.b\",\"targetId\":\"1\"}",
            "{\"action\":\"a.b\",\"targetType\":\"t\"}",
            "[]"
        }) {
            assertThatThrownBy(() -> recordAudit.record(event(UUID.randomUUID(), "identity.audit.recorded", payload)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(store.rows).isEmpty();
    }
}
