package com.edgefromzero.common.event;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Dead letters of the six schemas (ADM-06, ADM-03; Phase 2 decisions 31 and 49): infrastructure, not a facade, and
 * no business logic. A schema reaches SQL only through {@link EventSchemas#require}. A re-drive or a discard writes
 * only in the Dead letter's own schema: the conditional update (or delete) and the audit entry through that schema's
 * outbox ({@code <module>.audit.recorded}), in the caller's transaction.
 */
@Component
public class DeadLetters {

    /** The most characters of {@code error} a listing shows. */
    public static final int ERROR_PREVIEW = 500;

    public static final String REDRIVEN_ACTION = "dead-letter.redriven";
    public static final String DISCARDED_ACTION = "dead-letter.discarded";
    static final String TARGET = "dead-letter";

    public enum Status {
        DEAD,
        REDRIVE,
        REDRIVEN
    }

    /**
     * One Dead letter. {@code error} is cut to {@link #ERROR_PREVIEW} characters in a listing; {@code sensitive} is true
     * when the event kept no envelope (ADR 0025).
     */
    public record Item(
            UUID id,
            String module,
            UUID eventId,
            String subscriber,
            String eventType,
            Status status,
            String error,
            boolean sensitive,
            Instant createdAt,
            @Nullable Instant redrivenAt) {}

    /** One Dead letter with its full error and its envelope as JSON text (null when sensitive). */
    public record Detail(Item item, @Nullable String envelope) {}

    public record Page(List<Item> items, long total) {}

    /** Who acts, for the audit entry: the account, its handle and the request's address (null when there is none). */
    public record Actor(UUID id, String label, @Nullable String ip) {}

    /** The outcome of a re-drive or a discard. */
    public sealed interface Outcome {}

    /** Done; {@code item} is the row after the change (before the delete for a discard). */
    public record Done(Item item) implements Outcome {}

    public record NotFound() implements Outcome {}

    /** The status does not allow the action (a re-drive of a row not {@code DEAD}, a discard of one in {@code REDRIVE}). */
    public record StateInvalid() implements Outcome {}

    /** A sensitive Dead letter has no envelope to deliver again. */
    public record NotRedrivable() implements Outcome {}

    private final JdbcTemplate jdbc;
    private final AuditRecorder audit;
    private final Clock clock;

    public DeadLetters(JdbcTemplate jdbc, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** A page of the Dead letters in {@code status}, newest first; all six schemas when {@code module} is null. */
    @Transactional(readOnly = true)
    public Page list(@Nullable String module, Status status, int page, int size) {
        var schemas = module == null ? EventSchemas.ALL : List.of(EventSchemas.require(module));
        var union = new StringBuilder();
        var args = new ArrayList<Object>();
        for (var schema : schemas) {
            if (!union.isEmpty()) {
                union.append(" UNION ALL ");
            }
            union.append(select(schema, "left(error, " + ERROR_PREVIEW + ") AS error"))
                    .append(" WHERE status = ?");
            args.add(status.name());
        }
        var total = schemas.stream().mapToLong(s -> count(s, status)).sum();
        args.add(size);
        args.add((long) page * size);
        var items = jdbc.query(
                "SELECT * FROM (" + union + ") d ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                DeadLetters::item,
                args.toArray());
        return new Page(items, total);
    }

    /** The number of Dead letters in {@code status} per module, every module present, in {@link EventSchemas} order. */
    @Transactional(readOnly = true)
    public Map<String, Long> countByModule(Status status) {
        var counts = new LinkedHashMap<String, Long>();
        EventSchemas.ALL.forEach(schema -> counts.put(schema, count(schema, status)));
        return counts;
    }

    @Transactional(readOnly = true)
    public Optional<Detail> find(String module, UUID id) {
        var schema = EventSchemas.require(module);
        return jdbc
                .query(
                        select(schema, "error, envelope::text AS envelope") + " WHERE id = ?",
                        (rs, n) -> new Detail(item(rs, n), rs.getString("envelope")),
                        id)
                .stream()
                .findFirst();
    }

    /**
     * Sets a {@code DEAD} row with an envelope to {@code REDRIVE} (one conditional update; the relay delivers it in its
     * next round and sets {@code REDRIVEN}) and records {@code dead-letter.redriven} in the same schema.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome redrive(String module, UUID id, Actor actor) {
        var schema = EventSchemas.require(module);
        var updated = jdbc.update(
                "UPDATE " + schema + ".event_dead_letters SET status = 'REDRIVE', updated_at = ?"
                        + " WHERE id = ? AND status = 'DEAD' AND envelope IS NOT NULL",
                Timestamp.from(clock.instant()),
                id);
        var found = find(schema, id);
        if (updated == 0) {
            return found.<Outcome>map(d -> d.item().status() != Status.DEAD ? new StateInvalid() : new NotRedrivable())
                    .orElseGet(NotFound::new);
        }
        var item = found.orElseThrow().item();
        record(schema, REDRIVEN_ACTION, item, actor);
        return new Done(cut(item));
    }

    /** Deletes a row that is not in {@code REDRIVE} and records {@code dead-letter.discarded} in the same schema. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome discard(String module, UUID id, Actor actor) {
        var schema = EventSchemas.require(module);
        var deleted = jdbc.query(
                "DELETE FROM " + schema + ".event_dead_letters WHERE id = ? AND status <> 'REDRIVE' RETURNING '"
                        + schema + "' AS module, id, event_id, subscriber, event_type, status, left(error, "
                        + ERROR_PREVIEW + ") AS error, envelope IS NULL AS sensitive, created_at, redriven_at",
                DeadLetters::item,
                id);
        if (deleted.isEmpty()) {
            return find(schema, id).<Outcome>map(d -> new StateInvalid()).orElseGet(NotFound::new);
        }
        var item = deleted.get(0);
        record(schema, DISCARDED_ACTION, item, actor);
        return new Done(item);
    }

    private void record(String schema, String action, Item item, Actor actor) {
        var after = new LinkedHashMap<String, Object>();
        after.put("module", schema);
        after.put("eventType", item.eventType());
        after.put("subscriber", item.subscriber());
        audit.record(
                schema,
                new AuditEntry(
                        actor.id(),
                        actor.label(),
                        action,
                        TARGET,
                        item.id().toString(),
                        actor.ip(),
                        null,
                        after,
                        clock.instant()));
    }

    private long count(String schema, Status status) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM " + schema + ".event_dead_letters WHERE status = ?", Long.class, status.name());
        return count == null ? 0 : count;
    }

    /** The schema is one of {@link EventSchemas#ALL}, checked by the callers; {@code errorColumns} is a constant. */
    private static String select(String schema, String errorColumns) {
        return "SELECT '" + schema + "' AS module, id, event_id, subscriber, event_type, status, created_at,"
                + " redriven_at, envelope IS NULL AS sensitive, " + errorColumns + " FROM " + schema
                + ".event_dead_letters";
    }

    private static Item cut(Item item) {
        var error = item.error();
        return error.length() <= ERROR_PREVIEW
                ? item
                : new Item(
                        item.id(),
                        item.module(),
                        item.eventId(),
                        item.subscriber(),
                        item.eventType(),
                        item.status(),
                        error.substring(0, ERROR_PREVIEW),
                        item.sensitive(),
                        item.createdAt(),
                        item.redrivenAt());
    }

    private static Item item(ResultSet rs, int n) throws SQLException {
        var redriven = rs.getTimestamp("redriven_at");
        return new Item(
                rs.getObject("id", UUID.class),
                rs.getString("module"),
                rs.getObject("event_id", UUID.class),
                rs.getString("subscriber"),
                rs.getString("event_type"),
                Status.valueOf(rs.getString("status")),
                rs.getString("error"),
                rs.getBoolean("sensitive"),
                rs.getTimestamp("created_at").toInstant(),
                redriven == null ? null : redriven.toInstant());
    }
}
