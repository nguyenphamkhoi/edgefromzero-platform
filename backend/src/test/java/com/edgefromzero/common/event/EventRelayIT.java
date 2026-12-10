package com.edgefromzero.common.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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

@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@Import(EventRelayIT.Subscribers.class)
class EventRelayIT extends PostgresTestBase {

    private static final String SCHEMA = "forum";

    /** Subscribers of the tests; each owns one event-type prefix so the tests do not meet each other's events. */
    static class Probe {

        final Map<UUID, AtomicInteger> calls = new ConcurrentHashMap<>();
        final AtomicBoolean failing = new AtomicBoolean(true);

        void count(EventEnvelope e) {
            calls.computeIfAbsent(e.eventId(), id -> new AtomicInteger()).incrementAndGet();
        }

        int callsOf(UUID id) {
            var count = calls.get(id);
            return count == null ? 0 : count.get();
        }

        @EventSubscriber(name = "relaytest.recorder", patterns = "relaytest.ok.#", schema = SCHEMA)
        public void recorder(EventEnvelope e) {
            count(e);
        }

        @EventSubscriber(name = "relaytest.flaky", patterns = "relaytest.flaky.#", schema = SCHEMA)
        public void flaky(EventEnvelope e) {
            count(e);
            if (failing.get()) {
                throw new IllegalStateException("temporary failure");
            }
        }

        @EventSubscriber(name = "relaytest.contract", patterns = "relaytest.contract.#", schema = SCHEMA)
        public void contract(EventEnvelope e) {
            count(e);
            throw new IllegalArgumentException("payload lacks userId");
        }

        @EventSubscriber(
                name = "relaytest.mailer",
                patterns = "relaytest.mail.#",
                schema = SCHEMA,
                transactional = false)
        public void mailer(EventEnvelope e) {
            count(e);
            if (failing.get()) {
                throw new IllegalStateException("smtp down");
            }
        }
    }

    @TestConfiguration
    static class Subscribers {

        @Bean
        Probe probe() {
            return new Probe();
        }
    }

    @Autowired
    private Probe probe;

    @Autowired
    private OutboxPublisher publisher;

    @Autowired
    private EventRelay relay;

    @Autowired
    private InProcessEvents inProcess;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void reset() {
        probe.calls.clear();
        probe.failing.set(true);
    }

    private UUID publish(String type) {
        return new TransactionTemplate(transactionManager)
                .execute(s -> publisher.publish(SCHEMA, type, 1, Map.of("k", "v")));
    }

    private UUID publishSensitive(String type) {
        return new TransactionTemplate(transactionManager)
                .execute(s -> publisher.publishSensitive(SCHEMA, type, 1, Map.of("email", "a@b.c")));
    }

    private String status(UUID id) {
        return jdbc.queryForList("SELECT status FROM forum.outbox_events WHERE id = ?", String.class, id).stream()
                .findFirst()
                .orElse("DELETED");
    }

    private int attempts(UUID id) {
        return jdbc.queryForObject("SELECT attempts FROM forum.outbox_events WHERE id = ?", Integer.class, id);
    }

    private void makeDue(UUID id) {
        jdbc.update(
                "UPDATE forum.outbox_events SET next_attempt_at = ? WHERE id = ?", Timestamp.from(Instant.EPOCH), id);
    }

    private int inboxRows(UUID id, String subscriber) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM forum.inbox_events WHERE event_id = ? AND subscriber = ?",
                Integer.class,
                id,
                subscriber);
    }

    private Map<String, Object> deadLetter(UUID id) {
        return jdbc.queryForMap(
                "SELECT status, subscriber, envelope::text AS envelope, error FROM forum.event_dead_letters"
                        + " WHERE event_id = ?",
                id);
    }

    @Test
    void runRound_subscriberSucceeds_publishesOnceAndWritesTheInbox() {
        var id = publish("relaytest.ok.created");

        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(probe.callsOf(id)).isEqualTo(1);
        assertThat(inboxRows(id, "relaytest.recorder")).isEqualTo(1);
    }

    @Test
    void runRound_subscriberFails_producerCommitStaysAndTheRowIsRetriedLater() {
        var id = publish("relaytest.flaky.created");
        // The application clock, not the database's now(): a Docker VM clock may run ahead of the host's.
        var beforeRound = java.sql.Timestamp.from(Instant.now());

        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("PENDING");
        assertThat(attempts(id)).isEqualTo(1);
        var next = jdbc.queryForObject(
                "SELECT next_attempt_at > ? FROM forum.outbox_events WHERE id = ?", Boolean.class, beforeRound, id);
        assertThat(next).isTrue();
        assertThat(inboxRows(id, "relaytest.flaky")).isZero();
    }

    @Test
    void runRound_rowNotDueYet_isNotDelivered() {
        var id = publish("relaytest.flaky.later");
        relay.runRound(SCHEMA);

        relay.runRound(SCHEMA);

        assertThat(probe.callsOf(id)).isEqualTo(1);
        assertThat(attempts(id)).isEqualTo(1);
    }

    @Test
    void deliverTo_sameEventTwice_changesNothingTheSecondTime() {
        var envelope =
                new EventEnvelope(UUID.randomUUID(), "relaytest.ok.twice", 1, Instant.now(), SCHEMA, (JsonNode) null);

        inProcess.deliverTo("relaytest.recorder", envelope);
        inProcess.deliverTo("relaytest.recorder", envelope);

        assertThat(probe.callsOf(envelope.eventId())).isEqualTo(1);
        assertThat(inboxRows(envelope.eventId(), "relaytest.recorder")).isEqualTo(1);
    }

    @Test
    void runRound_eventAlreadyInTheInbox_doesNotCallTheSubscriberAgain() {
        var id = publish("relaytest.ok.duplicate");
        jdbc.update(
                "INSERT INTO forum.inbox_events (event_id, subscriber, processed_at) VALUES (?, 'relaytest.recorder', ?)",
                id,
                java.sql.Timestamp.from(Instant.now()));

        relay.runRound(SCHEMA);

        assertThat(probe.callsOf(id)).isZero();
        assertThat(status(id)).isEqualTo("PUBLISHED");
    }

    @Test
    void runRound_threeFailedRounds_giveADeadLetterAndPublishTheRow() {
        var id = publish("relaytest.flaky.dead");

        relay.runRound(SCHEMA);
        makeDue(id);
        relay.runRound(SCHEMA);
        assertThat(attempts(id)).isEqualTo(2);
        assertThat(status(id)).isEqualTo("PENDING");
        makeDue(id);
        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(probe.callsOf(id)).isEqualTo(3);
        var dead = deadLetter(id);
        assertThat(dead.get("status")).isEqualTo("DEAD");
        assertThat(dead.get("subscriber")).isEqualTo("relaytest.flaky");
        assertThat((String) dead.get("envelope")).contains(id.toString());
        assertThat((String) dead.get("error")).isEqualTo("java.lang.IllegalStateException");
    }

    @Test
    void runRound_contractError_givesADeadLetterAtOnce() {
        var id = publish("relaytest.contract.bad");

        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(probe.callsOf(id)).isEqualTo(1);
        assertThat(deadLetter(id).get("status")).isEqualTo("DEAD");
    }

    @Test
    void runRound_redriveDeadLetter_deliversItAndMarksItRedriven() {
        var id = publish("relaytest.flaky.redrive");
        for (var round = 0; round < 3; round++) {
            makeDue(id);
            relay.runRound(SCHEMA);
        }
        assertThat(deadLetter(id).get("status")).isEqualTo("DEAD");
        probe.failing.set(false);
        jdbc.update("UPDATE forum.event_dead_letters SET status = 'REDRIVE' WHERE event_id = ?", id);

        relay.runRound(SCHEMA);

        assertThat(deadLetter(id).get("status")).isEqualTo("REDRIVEN");
        assertThat(probe.callsOf(id)).isEqualTo(4);
        assertThat(inboxRows(id, "relaytest.flaky")).isEqualTo(1);
        var redrivenAt = jdbc.queryForObject(
                "SELECT redriven_at FROM forum.event_dead_letters WHERE event_id = ?", Timestamp.class, id);
        assertThat(redrivenAt).isNotNull();
    }

    @Test
    void runRound_redriveThatFailsAgain_staysDead() {
        var id = publish("relaytest.flaky.redrive-fails");
        for (var round = 0; round < 3; round++) {
            makeDue(id);
            relay.runRound(SCHEMA);
        }
        jdbc.update("UPDATE forum.event_dead_letters SET status = 'REDRIVE' WHERE event_id = ?", id);

        relay.runRound(SCHEMA);

        assertThat(deadLetter(id).get("status")).isEqualTo("DEAD");
        assertThat(probe.callsOf(id)).isEqualTo(4);
    }

    @Test
    void runRound_sensitiveEvent_deletesTheRowAfterDelivery() {
        var id = publishSensitive("relaytest.ok.sensitive");

        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("DELETED");
        assertThat(probe.callsOf(id)).isEqualTo(1);
    }

    @Test
    void runRound_sensitiveEventFails_leavesADeadLetterWithoutEnvelopeThatCannotBeRedriven() {
        var id = publishSensitive("relaytest.contract.sensitive");

        relay.runRound(SCHEMA);

        assertThat(status(id)).isEqualTo("DELETED");
        var dead = deadLetter(id);
        assertThat(dead.get("envelope")).isNull();
        jdbc.update("UPDATE forum.event_dead_letters SET status = 'REDRIVE' WHERE event_id = ?", id);

        relay.runRound(SCHEMA);

        assertThat(deadLetter(id).get("status")).isEqualTo("DEAD");
        assertThat(probe.callsOf(id)).isEqualTo(1);
    }

    @Test
    void runRound_nonTransactionalSubscriber_writesTheInboxOnlyAfterSuccess() {
        var id = publish("relaytest.mail.welcome");

        relay.runRound(SCHEMA);
        assertThat(inboxRows(id, "relaytest.mailer")).isZero();
        assertThat(status(id)).isEqualTo("PENDING");
        probe.failing.set(false);
        makeDue(id);
        relay.runRound(SCHEMA);

        assertThat(inboxRows(id, "relaytest.mailer")).isEqualTo(1);
        assertThat(status(id)).isEqualTo("PUBLISHED");
        assertThat(probe.callsOf(id)).isEqualTo(2);
    }

    @Test
    void runRound_twoRelaysAtOnce_deliverEachRowOnce() throws Exception {
        var ids = new ArrayList<UUID>();
        for (var i = 0; i < 60; i++) {
            ids.add(publish("relaytest.ok.parallel"));
        }
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<Integer>>();
            for (var relayNumber = 0; relayNumber < 2; relayNumber++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return relay.runRound(SCHEMA);
                }));
            }
            start.countDown();
            var finished = 0;
            for (var future : futures) {
                finished += future.get(60, TimeUnit.SECONDS);
            }

            assertThat(finished).isGreaterThanOrEqualTo(60);
        } finally {
            pool.shutdownNow();
        }

        for (var id : ids) {
            assertThat(status(id)).isEqualTo("PUBLISHED");
            assertThat(probe.callsOf(id)).isEqualTo(1);
        }
    }
}
