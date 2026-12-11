package com.edgefromzero.notification.newsletterissue.infrastructure;

import com.edgefromzero.notification.newsletterissue.application.IssueProgress;
import com.edgefromzero.notification.newsletterissue.application.NewsletterIssueStore;
import com.edgefromzero.notification.newsletterissue.application.StoredIssue;
import com.edgefromzero.notification.newsletterissue.domain.IssueStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

/** {@link NewsletterIssueStore} with plain SQL on the notification schema. */
@Repository
class JdbcNewsletterIssueStore implements NewsletterIssueStore {

    private static final String COLUMNS = "id, subject, body_html, post_id, status, recipient_count, sent_count,"
            + " started_at, finished_at, version, created_at, updated_at";
    private static final String TEMPLATE = "NEWSLETTER_ISSUE";

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    JdbcNewsletterIssueStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public void insert(UUID id, String subject, String bodyHtml, @Nullable UUID postId, String actor, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO notification.newsletter_issues (id, subject, body_html, post_id, status, created_at,"
                        + " updated_at, created_by, updated_by) VALUES (?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?)",
                id,
                subject,
                bodyHtml,
                postId,
                at,
                at,
                actor,
                actor);
    }

    @Override
    public Optional<StoredIssue> find(UUID id) {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM notification.newsletter_issues WHERE id = ?", this::row, id)
                .stream()
                .findFirst();
    }

    @Override
    public List<StoredIssue> page(@Nullable IssueStatus status, int page, int size) {
        var params = new MapSqlParameterSource()
                .addValue("status", status == null ? null : status.name())
                .addValue("limit", size)
                .addValue("offset", (long) page * size);
        return named.query(
                "SELECT " + COLUMNS + " FROM notification.newsletter_issues"
                        + " WHERE (CAST(:status AS VARCHAR) IS NULL OR status = :status)"
                        + " ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset",
                params,
                this::row);
    }

    @Override
    public long count(@Nullable IssueStatus status) {
        var total = named.queryForObject(
                "SELECT COUNT(*) FROM notification.newsletter_issues"
                        + " WHERE (CAST(:status AS VARCHAR) IS NULL OR status = :status)",
                new MapSqlParameterSource("status", status == null ? null : status.name()),
                Long.class);
        return total == null ? 0 : total;
    }

    @Override
    public boolean updateDraft(UUID id, String subject, String bodyHtml, long version, String actor, Instant now) {
        return jdbc.update(
                        "UPDATE notification.newsletter_issues SET subject = ?, body_html = ?, version = version + 1,"
                                + " updated_at = ?, updated_by = ? WHERE id = ? AND version = ? AND status = 'DRAFT'",
                        subject,
                        bodyHtml,
                        Timestamp.from(now),
                        actor,
                        id,
                        version)
                == 1;
    }

    @Override
    public boolean startSending(UUID id, int recipientCount, String actor, Instant now) {
        var at = Timestamp.from(now);
        try {
            return jdbc.update(
                            "UPDATE notification.newsletter_issues SET status = 'SENDING', recipient_count = ?,"
                                    + " started_at = ?, version = version + 1, updated_at = ?, updated_by = ?"
                                    + " WHERE id = ? AND status = 'DRAFT'",
                            recipientCount,
                            at,
                            at,
                            actor,
                            id)
                    == 1;
        } catch (DuplicateKeyException e) {
            throw new IssueSendInProgressException();
        }
    }

    @Override
    public Optional<StoredIssue> findSending() {
        return jdbc
                .query("SELECT " + COLUMNS + " FROM notification.newsletter_issues WHERE status = 'SENDING'", this::row)
                .stream()
                .findFirst();
    }

    @Override
    public Map<UUID, IssueProgress> progressOf(Collection<UUID> ids) {
        var result = new HashMap<UUID, IssueProgress>();
        if (ids.isEmpty()) {
            return result;
        }
        named.query(
                "SELECT s.issue_id, COUNT(*) AS queued,"
                        + " COUNT(*) FILTER (WHERE d.status = 'SENT') AS sent,"
                        + " COUNT(*) FILTER (WHERE d.status IN ('FAILED', 'DISCARDED')) AS failed,"
                        + " COUNT(*) FILTER (WHERE d.status = 'PENDING') AS pending"
                        + " FROM notification.newsletter_sends s"
                        + " JOIN notification.email_deliveries d ON d.id = s.delivery_id"
                        + " WHERE s.issue_id IN (:ids) GROUP BY s.issue_id",
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    result.put(
                            rs.getObject("issue_id", UUID.class),
                            new IssueProgress(
                                    rs.getInt("queued"), rs.getInt("sent"), rs.getInt("failed"), rs.getInt("pending")));
                });
        return result;
    }

    @Override
    public boolean finish(UUID id, int sentCount, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "UPDATE notification.newsletter_issues SET status = 'SENT', sent_count = ?, finished_at = ?,"
                                + " version = version + 1, updated_at = ? WHERE id = ? AND status = 'SENDING'",
                        sentCount,
                        at,
                        at,
                        id)
                == 1;
    }

    @Override
    public Optional<UUID> lastQueued(UUID issueId) {
        return jdbc
                .queryForList(
                        "SELECT subscriber_id FROM notification.newsletter_sends WHERE issue_id = ?"
                                + " ORDER BY subscriber_id DESC LIMIT 1",
                        UUID.class,
                        issueId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean insertSend(UUID issueId, UUID subscriberId, UUID deliveryId, Instant now) {
        return jdbc.update(
                        "INSERT INTO notification.newsletter_sends (issue_id, subscriber_id, delivery_id, created_at)"
                                + " VALUES (?, ?, ?, ?) ON CONFLICT (issue_id, subscriber_id) DO NOTHING",
                        issueId,
                        subscriberId,
                        deliveryId,
                        Timestamp.from(now))
                == 1;
    }

    @Override
    public int countConfirmed() {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification.newsletter_subscribers WHERE status = 'CONFIRMED'", Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<UUID> confirmedAfter(@Nullable UUID afterId, Instant confirmedBy, int limit) {
        var params = new MapSqlParameterSource()
                .addValue("after", afterId)
                .addValue("by", Timestamp.from(confirmedBy))
                .addValue("limit", limit);
        return named.queryForList(
                "SELECT id FROM notification.newsletter_subscribers WHERE status = 'CONFIRMED'"
                        + " AND confirmed_at <= :by AND (CAST(:after AS UUID) IS NULL OR id > :after)"
                        + " ORDER BY id LIMIT :limit",
                params,
                UUID.class);
    }

    @Override
    public Optional<String> confirmedAddress(UUID subscriberId) {
        return jdbc
                .queryForList(
                        "SELECT email FROM notification.newsletter_subscribers WHERE id = ? AND status = 'CONFIRMED'"
                                + " FOR SHARE",
                        String.class,
                        subscriberId)
                .stream()
                .findFirst();
    }

    @Override
    public int pendingNewsletterDeliveries() {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification.email_deliveries WHERE status = 'PENDING' AND priority = 'NEWSLETTER'",
                Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public int sentToday(Instant now) {
        var rows = jdbc.queryForList(
                "SELECT sent FROM notification.daily_mail_count WHERE day = ?",
                Integer.class,
                LocalDate.ofInstant(now, ZoneOffset.UTC));
        return rows.isEmpty() ? 0 : rows.get(0);
    }

    @Override
    public int testSendsSince(UUID userId, Instant since) {
        var count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification.email_deliveries WHERE user_id = ? AND template_code = ?"
                        + " AND unsubscribe_type IS NULL AND created_at > ?",
                Integer.class,
                userId,
                TEMPLATE,
                Timestamp.from(since));
        return count == null ? 0 : count;
    }

    private StoredIssue row(ResultSet rs, int rowNum) throws SQLException {
        return new StoredIssue(
                rs.getObject("id", UUID.class),
                rs.getString("subject"),
                rs.getString("body_html"),
                rs.getObject("post_id", UUID.class),
                IssueStatus.valueOf(rs.getString("status")),
                rs.getInt("recipient_count"),
                rs.getInt("sent_count"),
                instant(rs, "started_at"),
                instant(rs, "finished_at"),
                rs.getLong("version"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
