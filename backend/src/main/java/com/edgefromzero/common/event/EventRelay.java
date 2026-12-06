package com.edgefromzero.common.event;

import com.edgefromzero.common.id.Ids;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * One round of the relay of one schema (ADR 0004): take at most 100 due rows {@code FOR UPDATE SKIP LOCKED} in a short
 * transaction, deliver them outside it, record each outcome in another.
 *
 * <p>The claim also pushes {@code next_attempt_at} a minute ahead, so a second relay that runs while this one delivers
 * does not take the same rows (a crash simply retries them after the minute). Outcome of a row: every matching
 * subscriber returned or already processed, or none matches, gives {@code PUBLISHED} (a sensitive row is deleted); an
 * {@link IllegalArgumentException} gives a dead letter at once; another failure gives {@code attempts + 1} and a backoff,
 * and at the third failed round a dead letter for each failing subscriber. A dead letter set to {@code REDRIVE} is
 * delivered in the next round and becomes {@code REDRIVEN}; one without an envelope (sensitive) goes back to
 * {@code DEAD}.
 */
@Component
public class EventRelay {

    static final int BATCH_SIZE = 100;
    static final Duration CLAIM_LEASE = Duration.ofMinutes(1);

    private static final Logger LOG = LoggerFactory.getLogger(EventRelay.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final EventSubscriberRegistry registry;
    private final SubscriberDelivery delivery;

    public EventRelay(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            Clock clock,
            EventSubscriberRegistry registry,
            SubscriberDelivery delivery) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.registry = registry;
        this.delivery = delivery;
    }

    /** Runs one round for the schema; returns the number of outbox rows that were finished (published or deleted). */
    public int runRound(String schema) {
        EventSchemas.require(schema);
        var redrives = transactions.execute(status -> claimRedrives(schema));
        for (var redrive : redrives) {
            redrive(schema, redrive);
        }
        var due = transactions.execute(status -> claimDue(schema));
        var finished = 0;
        for (var row : due) {
            if (deliverRow(row)) {
                finished++;
            }
        }
        return finished;
    }

    // ---- outbox rows ----

    private List<DueRow> claimDue(String schema) {
        var now = clock.instant();
        var rows = jdbc.query(
                "SELECT id, event_type, event_version, payload::text AS payload, sensitive, attempts, created_at FROM "
                        + schema + ".outbox_events WHERE status = 'PENDING' AND next_attempt_at <= ?"
                        + " ORDER BY created_at, id LIMIT " + BATCH_SIZE + " FOR UPDATE SKIP LOCKED",
                (rs, n) -> new DueRow(
                        schema,
                        rs.getObject("id", UUID.class),
                        rs.getString("event_type"),
                        rs.getInt("event_version"),
                        rs.getString("payload"),
                        rs.getBoolean("sensitive"),
                        rs.getInt("attempts"),
                        rs.getTimestamp("created_at").toInstant()),
                Timestamp.from(now));
        var lease = Timestamp.from(now.plus(CLAIM_LEASE));
        jdbc.batchUpdate(
                "UPDATE " + schema + ".outbox_events SET next_attempt_at = ? WHERE id = ?",
                rows,
                BATCH_SIZE,
                (ps, row) -> {
                    ps.setTimestamp(1, lease);
                    ps.setObject(2, row.id());
                });
        return rows;
    }

    /** True when the row is finished (published or deleted); false when it stays for a retry. */
    private boolean deliverRow(DueRow row) {
        var failures = new ArrayList<Failure>();
        var envelope = envelopeOf(row);
        if (envelope == null) {
            failures.add(new Failure("relay", new IllegalStateException("unreadable payload")));
        } else {
            var skipped = row.attempts() > 0 ? deadLetterSubscribers(row) : Set.<String>of();
            for (var subscription : registry.matching(row.type())) {
                if (skipped.contains(subscription.name())) {
                    continue;
                }
                try {
                    delivery.deliver(subscription, envelope);
                } catch (Exception e) {
                    // Class name only: an exception message may hold personal data.
                    LOG.warn(
                            "Subscriber {} failed on event {} ({}): {}",
                            subscription.name(),
                            row.id(),
                            row.type(),
                            e.getClass().getName());
                    failures.add(new Failure(subscription.name(), e));
                }
            }
        }
        var retryable = failures.stream()
                .filter(f -> !RelayPolicy.isContractError(f.error()))
                .toList();
        var failedRounds = row.attempts() + 1;
        var next = RelayPolicy.next(failedRounds, retryable.size());
        transactions.executeWithoutResult(status -> {
            if (next == RelayPolicy.Next.RETRY) {
                // Contract errors are final already; the retryable ones get their dead letter at the last round.
                failures.stream()
                        .filter(f -> RelayPolicy.isContractError(f.error()))
                        .forEach(f -> deadLetter(row, envelope, f));
                var delay = RelayPolicy.backoff(failedRounds);
                jdbc.update(
                        "UPDATE " + row.schema() + ".outbox_events SET attempts = ?, next_attempt_at = ? WHERE id = ?",
                        failedRounds,
                        Timestamp.from(clock.instant().plus(delay)),
                        row.id());
            } else {
                failures.forEach(f -> deadLetter(row, envelope, f));
                finish(row);
            }
        });
        return next == RelayPolicy.Next.FINISH;
    }

    private EventEnvelope envelopeOf(DueRow row) {
        try {
            return new EventEnvelope(
                    row.id(),
                    row.type(),
                    row.version(),
                    row.createdAt(),
                    row.schema(),
                    objectMapper.readTree(row.payload()));
        } catch (JsonProcessingException e) {
            LOG.error("Event {} has an unreadable payload", row.id());
            return null;
        }
    }

    private Set<String> deadLetterSubscribers(DueRow row) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT subscriber FROM " + row.schema() + ".event_dead_letters WHERE event_id = ?",
                String.class,
                row.id()));
    }

    private void finish(DueRow row) {
        if (row.sensitive()) {
            jdbc.update("DELETE FROM " + row.schema() + ".outbox_events WHERE id = ?", row.id());
        } else {
            jdbc.update(
                    "UPDATE " + row.schema() + ".outbox_events SET status = 'PUBLISHED', published_at = ? WHERE id = ?",
                    Timestamp.from(clock.instant()),
                    row.id());
        }
    }

    /** A sensitive event keeps no envelope (ADR 0025); the conflict means an earlier round wrote it already. */
    private void deadLetter(DueRow row, EventEnvelope envelope, Failure failure) {
        var now = Timestamp.from(clock.instant());
        var json = row.sensitive() || envelope == null ? null : toJson(envelope);
        jdbc.update(
                "INSERT INTO " + row.schema() + ".event_dead_letters (id, event_id, subscriber, event_type, envelope,"
                        + " error, status, created_at, updated_at) VALUES (?, ?, ?, ?, CAST(? AS JSONB), ?, 'DEAD', ?, ?)"
                        + " ON CONFLICT (event_id, subscriber) DO NOTHING",
                Ids.newId(),
                row.id(),
                failure.subscriber(),
                row.type(),
                json,
                RelayPolicy.describe(failure.error()),
                now,
                now);
        LOG.error("Dead letter for event {} ({}), subscriber {}", row.id(), row.type(), failure.subscriber());
    }

    private String toJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The envelope is not JSON", e);
        }
    }

    // ---- dead letters set to REDRIVE ----

    private List<RedriveRow> claimRedrives(String schema) {
        // A sensitive dead letter has no envelope and cannot be re-driven: it stays DEAD.
        jdbc.update(
                "UPDATE " + schema + ".event_dead_letters SET status = 'DEAD', updated_at = ?"
                        + " WHERE status = 'REDRIVE' AND envelope IS NULL",
                Timestamp.from(clock.instant()));
        return jdbc.query(
                "SELECT id, subscriber, envelope::text AS envelope FROM " + schema
                        + ".event_dead_letters WHERE status = 'REDRIVE' ORDER BY updated_at, id LIMIT " + BATCH_SIZE
                        + " FOR UPDATE SKIP LOCKED",
                (rs, n) -> new RedriveRow(
                        rs.getObject("id", UUID.class), rs.getString("subscriber"), rs.getString("envelope")));
    }

    private void redrive(String schema, RedriveRow row) {
        String error = null;
        try {
            var subscription = registry.byName(row.subscriber());
            if (subscription == null) {
                throw new IllegalArgumentException("Unknown subscriber " + row.subscriber());
            }
            delivery.deliver(subscription, objectMapper.readValue(row.envelope(), EventEnvelope.class));
        } catch (Exception e) {
            LOG.warn(
                    "Re-drive of dead letter {} failed: {}",
                    row.id(),
                    e.getClass().getName());
            error = RelayPolicy.describe(e);
        }
        var now = Timestamp.from(clock.instant());
        if (error == null) {
            jdbc.update(
                    "UPDATE " + schema + ".event_dead_letters SET status = 'REDRIVEN', redriven_at = ?, updated_at = ?"
                            + " WHERE id = ?",
                    now,
                    now,
                    row.id());
        } else {
            jdbc.update(
                    "UPDATE " + schema + ".event_dead_letters SET status = 'DEAD', error = ?, updated_at = ?"
                            + " WHERE id = ?",
                    error,
                    now,
                    row.id());
        }
    }

    private record DueRow(
            String schema,
            UUID id,
            String type,
            int version,
            String payload,
            boolean sensitive,
            int attempts,
            Instant createdAt) {}

    private record RedriveRow(UUID id, String subscriber, String envelope) {}

    private record Failure(String subscriber, Exception error) {}
}
