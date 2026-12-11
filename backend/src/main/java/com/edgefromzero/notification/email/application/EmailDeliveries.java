package com.edgefromzero.notification.email.application;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.notification.email.domain.DeliveryScope;
import com.edgefromzero.notification.email.domain.DeliveryStatus;
import com.edgefromzero.notification.email.domain.EmailPriority;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * SQL of {@code notification.email_deliveries} and {@code daily_mail_count}. Every method runs in the caller's
 * transaction.
 */
@Component
class EmailDeliveries {

    /**
     * A row taken by the sender job, with its unsubscribe scope ({@code unsubscribeType} null = none; NTF-04). The address
     * is personal data, so {@code toString} leaves it out.
     */
    record Due(
            UUID id,
            String to,
            UUID userId,
            String templateCode,
            Map<String, Object> variables,
            EmailPriority priority,
            String unsubscribeType,
            UUID unsubscribeSubscriberId,
            int attempts) {

        @Override
        public String toString() {
            return "Due[id=" + id + ", template=" + templateCode + "]";
        }
    }

    /**
     * A delivery as the Administrators' list shows it (ADM-06), without its variables. The address is personal data, so
     * {@code toString} leaves it out.
     */
    record Listed(
            UUID id,
            String to,
            UUID userId,
            String templateCode,
            EmailPriority priority,
            DeliveryStatus status,
            int attempts,
            String lastError,
            Instant nextAttemptAt,
            Instant createdAt) {

        @Override
        public String toString() {
            return "Listed[id=" + id + ", template=" + templateCode + ", status=" + status + "]";
        }
    }

    private static final String LISTED_COLUMNS = "id, to_address, user_id, template_code, priority, status, attempts,"
            + " last_error, next_attempt_at, created_at";

    private static final TypeReference<Map<String, Object>> VARIABLES = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    EmailDeliveries(JdbcTemplate jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** {@code scope} null: an email without unsubscribe headers. Returns the new row's id. */
    UUID insertPending(
            String to,
            UUID userId,
            String templateCode,
            Map<String, Object> variables,
            EmailPriority priority,
            DeliveryScope scope) {
        var now = Timestamp.from(clock.instant());
        var id = Ids.newId();
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables, sensitive,"
                        + " priority, status, attempts, next_attempt_at, created_at, unsubscribe_type,"
                        + " unsubscribe_subscriber_id) VALUES (?, ?, ?, ?, ?::jsonb, FALSE, ?, 'PENDING', 0, ?, ?, ?, ?)",
                id,
                to,
                userId,
                templateCode,
                toJson(variables),
                priority.name(),
                now,
                now,
                scope == null ? null : scope.type(),
                scope == null ? null : scope.subscriberId());
        return id;
    }

    /** Records a sensitive email already sent: no variables, so the single-use link is never stored. */
    void insertSensitiveSent(String to, UUID userId, String templateCode) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables, sensitive,"
                        + " priority, status, attempts, next_attempt_at, sent_at, created_at)"
                        + " VALUES (?, ?, ?, ?, NULL, TRUE, 'ACCOUNT', 'SENT', 1, ?, ?, ?)",
                Ids.newId(),
                to,
                userId,
                templateCode,
                now,
                now,
                now);
    }

    int sentToday() {
        return sentOn(today());
    }

    /** The emails counted against the Daily cap on this UTC day; 0 without a row. */
    int sentOn(LocalDate day) {
        var rows =
                jdbc.queryForList("SELECT sent FROM notification.daily_mail_count WHERE day = ?", Integer.class, day);
        return rows.isEmpty() ? 0 : rows.get(0);
    }

    /** One upsert per send, counted on the UTC day. */
    void countSend() {
        jdbc.update(
                "INSERT INTO notification.daily_mail_count (day, sent) VALUES (?, 1)"
                        + " ON CONFLICT (day) DO UPDATE SET sent = notification.daily_mail_count.sent + 1",
                today());
    }

    /** Takes due account rows (they ignore the daily cap); see {@link #claim}. */
    List<Due> claimAccount(int limit, Duration lease) {
        return claim("priority = 'ACCOUNT'", limit, lease);
    }

    /** Takes at most {@code limit} due rows of the other priorities, the highest priority first. */
    List<Due> claimOthers(int limit, Duration lease) {
        return limit <= 0 ? List.of() : claim("priority <> 'ACCOUNT'", limit, lease);
    }

    /**
     * Takes due rows {@code FOR UPDATE SKIP LOCKED} and moves their {@code next_attempt_at} by the lease, so no other
     * round takes them.
     */
    private List<Due> claim(String priorityFilter, int limit, Duration lease) {
        var now = clock.instant();
        var rows = jdbc.query(
                "SELECT id, to_address, user_id, template_code, variables::text AS variables, priority, attempts,"
                        + " unsubscribe_type, unsubscribe_subscriber_id"
                        + " FROM notification.email_deliveries WHERE status = 'PENDING' AND next_attempt_at <= ? AND "
                        + priorityFilter
                        + " ORDER BY CASE priority WHEN 'ACCOUNT' THEN 0 WHEN 'NOTIFICATION' THEN 1 WHEN 'DIGEST' THEN 2"
                        + " ELSE 3 END, next_attempt_at, id LIMIT ? FOR UPDATE SKIP LOCKED",
                (rs, n) -> new Due(
                        rs.getObject("id", UUID.class),
                        rs.getString("to_address"),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("template_code"),
                        fromJson(rs.getString("variables")),
                        EmailPriority.valueOf(rs.getString("priority")),
                        rs.getString("unsubscribe_type"),
                        rs.getObject("unsubscribe_subscriber_id", UUID.class),
                        rs.getInt("attempts")),
                Timestamp.from(now),
                limit);
        var leased = Timestamp.from(now.plus(lease));
        for (var row : rows) {
            jdbc.update("UPDATE notification.email_deliveries SET next_attempt_at = ? WHERE id = ?", leased, row.id());
        }
        return rows;
    }

    void markSent(UUID id) {
        jdbc.update(
                "UPDATE notification.email_deliveries SET status = 'SENT', attempts = attempts + 1, sent_at = ?,"
                        + " last_error = NULL WHERE id = ?",
                Timestamp.from(clock.instant()),
                id);
    }

    void markRetry(UUID id, Instant nextAttempt, String error) {
        jdbc.update(
                "UPDATE notification.email_deliveries SET attempts = attempts + 1, next_attempt_at = ?, last_error = ?"
                        + " WHERE id = ?",
                Timestamp.from(nextAttempt),
                error,
                id);
    }

    void markFailed(UUID id, String error) {
        jdbc.update(
                "UPDATE notification.email_deliveries SET status = 'FAILED', attempts = attempts + 1, last_error = ?"
                        + " WHERE id = ?",
                error,
                id);
    }

    /** One page in {@code status}, of one template when {@code template} is not null, newest first. */
    List<Listed> find(DeliveryStatus status, String template, int page, int size) {
        return jdbc.query(
                "SELECT " + LISTED_COLUMNS + " FROM notification.email_deliveries WHERE status = ?"
                        + " AND (CAST(? AS VARCHAR) IS NULL OR template_code = ?)"
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                EmailDeliveries::listed,
                status.name(),
                template,
                template,
                size,
                (long) page * size);
    }

    long count(DeliveryStatus status, String template) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM notification.email_deliveries WHERE status = ?"
                        + " AND (CAST(? AS VARCHAR) IS NULL OR template_code = ?)",
                Long.class,
                status.name(),
                template,
                template);
        return count == null ? 0 : count;
    }

    Optional<Listed> findListed(UUID id) {
        return jdbc
                .query(
                        "SELECT " + LISTED_COLUMNS + " FROM notification.email_deliveries WHERE id = ?",
                        EmailDeliveries::listed,
                        id)
                .stream()
                .findFirst();
    }

    /** {@code FAILED} to {@code PENDING} with no attempts, due now; false when the row is not {@code FAILED}. */
    boolean retryFailed(UUID id) {
        return jdbc.update(
                        "UPDATE notification.email_deliveries SET status = 'PENDING', attempts = 0, next_attempt_at = ?"
                                + " WHERE id = ? AND status = 'FAILED'",
                        Timestamp.from(clock.instant()),
                        id)
                == 1;
    }

    /** {@code FAILED} to {@code DISCARDED}; false when the row is not {@code FAILED}. */
    boolean discardFailed(UUID id) {
        return jdbc.update(
                        "UPDATE notification.email_deliveries SET status = 'DISCARDED' WHERE id = ? AND status = 'FAILED'",
                        id)
                == 1;
    }

    private static Listed listed(ResultSet rs, int n) throws SQLException {
        return new Listed(
                rs.getObject("id", UUID.class),
                rs.getString("to_address"),
                rs.getObject("user_id", UUID.class),
                rs.getString("template_code"),
                EmailPriority.valueOf(rs.getString("priority")),
                DeliveryStatus.valueOf(rs.getString("status")),
                rs.getInt("attempts"),
                rs.getString("last_error"),
                rs.getTimestamp("next_attempt_at").toInstant(),
                rs.getTimestamp("created_at").toInstant());
    }

    /**
     * {@code PENDING} deliveries of the member, of every priority but {@code ACCOUNT}, to {@code DISCARDED} (the member
     * was banned, Phase 2 plan decision 34); returns how many.
     */
    int discardPendingOf(UUID userId) {
        return jdbc.update(
                "UPDATE notification.email_deliveries SET status = 'DISCARDED' WHERE user_id = ? AND status = 'PENDING'"
                        + " AND priority <> 'ACCOUNT'",
                userId);
    }

    /** Deletes every delivery of the member (IDN-13: the account is deleted); returns how many. */
    int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM notification.email_deliveries WHERE user_id = ?", userId);
    }

    int deleteSentBefore(Instant cutoff) {
        return jdbc.update(
                "DELETE FROM notification.email_deliveries WHERE status = 'SENT' AND sent_at < ?",
                Timestamp.from(cutoff));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private String toJson(Map<String, Object> variables) {
        try {
            return variables == null ? null : objectMapper.writeValueAsString(variables);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("variables are not serialisable", e);
        }
    }

    private Map<String, Object> fromJson(String json) {
        try {
            return json == null ? Map.of() : objectMapper.readValue(json, VARIABLES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("unreadable delivery variables", e);
        }
    }
}
