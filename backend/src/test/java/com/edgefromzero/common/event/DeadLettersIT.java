package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ADM-06 slice A0 against PostgreSQL (skipped without Docker): {@link DeadLetters} over the six schemas, the conditional
 * re-drive under concurrency, the relay's delivery of a re-driven row, and the audit entry in the row's own outbox.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@Import(DeadLettersIT.Subscribers.class)
class DeadLettersIT extends PostgresTestBase {

    private static final String SUBSCRIBER = "deadletterstest.probe";

    static class Probe {

        final Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();

        @EventSubscriber(name = SUBSCRIBER, patterns = "deadletterstest.#", schema = "forum")
        public void probe(EventEnvelope e) {
            calls.computeIfAbsent(e.eventId(), id -> new AtomicInteger()).incrementAndGet();
        }
    }

    @TestConfiguration
    static class Subscribers {

        @Bean
        Probe deadLettersProbe() {
            return new Probe();
        }
    }

    @Autowired
    private DeadLetters deadLetters;

    @Autowired
    private EventRelay relay;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Probe probe;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final DeadLetters.Actor actor = new DeadLetters.Actor(UUID.randomUUID(), "root", "203.0.113.9");
    private Instant base;

    @BeforeEach
    void clean() {
        EventSchemas.ALL.forEach(s -> jdbc.update("DELETE FROM " + s + ".event_dead_letters"));
        probe.calls.clear();
        base = Instant.now().minusSeconds(3600);
    }

    private UUID plant(String schema, String status, boolean sensitive, Instant createdAt, String error) {
        var id = UUID.randomUUID();
        var eventId = UUID.randomUUID();
        String envelope = null;
        if (!sensitive) {
            try {
                envelope = mapper.writeValueAsString(new EventEnvelope(
                        eventId, "deadletterstest.happened", 1, createdAt, schema, mapper.readTree("{\"k\":1}")));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        jdbc.update(
                "INSERT INTO " + schema + ".event_dead_letters (id, event_id, subscriber, event_type, envelope, error,"
                        + " status, created_at, updated_at) VALUES (?, ?, ?, ?, CAST(? AS JSONB), ?, ?, ?, ?)",
                id,
                eventId,
                SUBSCRIBER,
                "deadletterstest.happened",
                envelope,
                error,
                status,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        return id;
    }

    private UUID plant(String schema, String status) {
        return plant(schema, status, false, base, "IllegalStateException: boom");
    }

    private <T> T inTransaction(java.util.function.Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(s -> work.get());
    }

    private String status(String schema, UUID id) {
        return jdbc
                .queryForList("SELECT status FROM " + schema + ".event_dead_letters WHERE id = ?", String.class, id)
                .stream()
                .findFirst()
                .orElse("DELETED");
    }

    private int auditRows(String schema, UUID deadLetterId, String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + schema + ".outbox_events WHERE event_type = ?"
                        + " AND payload->>'targetId' = ? AND payload->>'action' = ?",
                Integer.class,
                schema + ".audit.recorded",
                deadLetterId.toString(),
                action);
    }

    @Test
    void list_rowsInEverySchema_appearWithTheirModuleNewestFirst() {
        for (var i = 0; i < EventSchemas.ALL.size(); i++) {
            plant(EventSchemas.ALL.get(i), "DEAD", false, base.plusSeconds(i), "IllegalStateException: boom");
        }

        var page = deadLetters.list(null, DeadLetters.Status.DEAD, 0, 25);

        assertThat(page.total()).isEqualTo(6);
        assertThat(page.items())
                .extracting(DeadLetters.Item::module)
                .containsExactly("admin", "notification", "journal", "forum", "content", "identity");
    }

    @Test
    void list_moduleStatusAndPaging_filter() {
        plant("forum", "DEAD", false, base, "e1");
        plant("forum", "DEAD", false, base.plusSeconds(1), "e2");
        plant("forum", "REDRIVEN");
        plant("identity", "DEAD");

        var forum = deadLetters.list("forum", DeadLetters.Status.DEAD, 0, 1);
        var second = deadLetters.list("forum", DeadLetters.Status.DEAD, 1, 1);
        var redriven = deadLetters.list(null, DeadLetters.Status.REDRIVEN, 0, 25);

        assertThat(forum.total()).isEqualTo(2);
        assertThat(forum.items()).extracting(DeadLetters.Item::error).containsExactly("e2");
        assertThat(second.items()).extracting(DeadLetters.Item::error).containsExactly("e1");
        assertThat(redriven.total()).isEqualTo(1);
        assertThat(redriven.items().get(0).status()).isEqualTo(DeadLetters.Status.REDRIVEN);
    }

    @Test
    void list_longError_isCutTo500CharactersButFindKeepsIt() {
        var id = plant("content", "DEAD", false, base, "x".repeat(800));

        var listed = deadLetters.list("content", DeadLetters.Status.DEAD, 0, 25);
        var detail = deadLetters.find("content", id).orElseThrow();

        assertThat(listed.items().get(0).error()).hasSize(500);
        assertThat(detail.item().error()).hasSize(800);
        assertThat(detail.envelope()).contains("deadletterstest.happened");
    }

    @Test
    void find_sensitive_hasNoEnvelope() {
        var id = plant("identity", "DEAD", true, base, "boom");

        var detail = deadLetters.find("identity", id).orElseThrow();

        assertThat(detail.item().sensitive()).isTrue();
        assertThat(detail.envelope()).isNull();
    }

    @Test
    void countByModule_equalsTheListingTotals() {
        plant("forum", "DEAD");
        plant("forum", "DEAD");
        plant("journal", "DEAD");
        plant("admin", "REDRIVE");

        var counts = deadLetters.countByModule(DeadLetters.Status.DEAD);

        assertThat(counts)
                .containsExactly(
                        Map.entry("identity", 0L),
                        Map.entry("content", 0L),
                        Map.entry("forum", 2L),
                        Map.entry("journal", 1L),
                        Map.entry("notification", 0L),
                        Map.entry("admin", 0L));
        for (var schema : EventSchemas.ALL) {
            assertThat(counts.get(schema))
                    .isEqualTo(deadLetters
                            .list(schema, DeadLetters.Status.DEAD, 0, 100)
                            .total());
        }
        assertThat(deadLetters.countByModule(DeadLetters.Status.REDRIVE).get("admin"))
                .isEqualTo(1L);
    }

    @Test
    void redrive_deadRow_setsRedriveAndRecordsTheAuditInItsOwnOutboxOnly() {
        var id = plant("forum", "DEAD");

        var outcome = inTransaction(() -> deadLetters.redrive("forum", id, actor));

        assertThat(outcome).isInstanceOf(DeadLetters.Done.class);
        assertThat(((DeadLetters.Done) outcome).item().status()).isEqualTo(DeadLetters.Status.REDRIVE);
        assertThat(status("forum", id)).isEqualTo("REDRIVE");
        assertThat(auditRows("forum", id, DeadLetters.REDRIVEN_ACTION)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM admin.outbox_events WHERE payload->>'targetId' = ?",
                        Integer.class,
                        id.toString()))
                .isZero();
        var payload = jdbc.queryForObject(
                "SELECT payload::text FROM forum.outbox_events WHERE payload->>'targetId' = ?",
                String.class,
                id.toString());
        assertThat(payload)
                .contains("\"targetType\": \"dead-letter\"", "\"actorLabel\": \"root\"", "\"module\": \"forum\"")
                .contains("\"subscriber\": \"" + SUBSCRIBER + "\"");
    }

    @Test
    void redrive_thenRelayRound_deliversItAgainAndMarksItRedriven() {
        var id = plant("forum", "DEAD");
        var eventId = jdbc.queryForObject("SELECT event_id FROM forum.event_dead_letters WHERE id = ?", UUID.class, id);
        inTransaction(() -> deadLetters.redrive("forum", id, actor));

        relay.runRound("forum");

        assertThat(status("forum", id)).isEqualTo("REDRIVEN");
        assertThat(jdbc.queryForObject(
                        "SELECT redriven_at FROM forum.event_dead_letters WHERE id = ?", Timestamp.class, id))
                .isNotNull();
        assertThat(probe.calls.get(eventId)).hasValue(1);
    }

    @Test
    void redrive_twoAtOnce_oneDoneOneStateInvalid() throws Exception {
        var id = plant("journal", "DEAD");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<DeadLetters.Outcome>>();
            for (var i = 0; i < 2; i++) {
                calls.add(() -> {
                    start.await();
                    return inTransaction(() -> deadLetters.redrive("journal", id, actor));
                });
            }
            var futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            var outcomes = new ArrayList<DeadLetters.Outcome>();
            for (var f : futures) {
                outcomes.add(f.get());
            }

            assertThat(outcomes).filteredOn(o -> o instanceof DeadLetters.Done).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(o -> o instanceof DeadLetters.StateInvalid)
                    .hasSize(1);
            assertThat(auditRows("journal", id, DeadLetters.REDRIVEN_ACTION)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void redrive_sensitive_isNotRedrivable() {
        var id = plant("identity", "DEAD", true, base, "boom");

        var outcome = inTransaction(() -> deadLetters.redrive("identity", id, actor));

        assertThat(outcome).isInstanceOf(DeadLetters.NotRedrivable.class);
        assertThat(status("identity", id)).isEqualTo("DEAD");
        assertThat(auditRows("identity", id, DeadLetters.REDRIVEN_ACTION)).isZero();
    }

    @Test
    void redrive_unknownIdOrNotDead_givesNotFoundOrStateInvalid() {
        var redriven = plant("content", "REDRIVEN");

        assertThat(inTransaction(() -> deadLetters.redrive("content", UUID.randomUUID(), actor)))
                .isInstanceOf(DeadLetters.NotFound.class);
        assertThat(inTransaction(() -> deadLetters.redrive("content", redriven, actor)))
                .isInstanceOf(DeadLetters.StateInvalid.class);
    }

    @Test
    void discard_deadOrSensitive_deletesTheRowAndRecordsTheAudit() {
        var dead = plant("notification", "DEAD");
        var sensitive = plant("notification", "DEAD", true, base, "boom");

        var first = inTransaction(() -> deadLetters.discard("notification", dead, actor));
        var second = inTransaction(() -> deadLetters.discard("notification", sensitive, actor));

        assertThat(List.of(first, second)).allMatch(o -> o instanceof DeadLetters.Done);
        assertThat(status("notification", dead)).isEqualTo("DELETED");
        assertThat(status("notification", sensitive)).isEqualTo("DELETED");
        assertThat(auditRows("notification", dead, DeadLetters.DISCARDED_ACTION))
                .isEqualTo(1);
    }

    @Test
    void discard_redriveRow_isStateInvalidAndUnknownIsNotFound() {
        var id = plant("admin", "REDRIVE");

        assertThat(inTransaction(() -> deadLetters.discard("admin", id, actor)))
                .isInstanceOf(DeadLetters.StateInvalid.class);
        assertThat(inTransaction(() -> deadLetters.discard("admin", UUID.randomUUID(), actor)))
                .isInstanceOf(DeadLetters.NotFound.class);
        assertThat(status("admin", id)).isEqualTo("REDRIVE");
    }

    @Test
    void anyAction_unknownSchema_isRefusedBeforeSql() {
        assertThatThrownBy(() -> deadLetters.find("public; DROP TABLE x", UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> deadLetters.list("billing", DeadLetters.Status.DEAD, 0, 25))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void redrive_outsideATransaction_isRefused() {
        var id = plant("forum", "DEAD");

        assertThatThrownBy(() -> deadLetters.redrive("forum", id, actor))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }
}
