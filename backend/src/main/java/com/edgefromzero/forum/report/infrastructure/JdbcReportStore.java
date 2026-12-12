package com.edgefromzero.forum.report.infrastructure;

import com.edgefromzero.forum.report.application.QueueFilter;
import com.edgefromzero.forum.report.application.QueueItemKind;
import com.edgefromzero.forum.report.application.ReportStore;
import com.edgefromzero.forum.report.domain.ReportDecision;
import com.edgefromzero.forum.report.domain.ReportReason;
import com.edgefromzero.forum.report.domain.ReportStatus;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReportStore implements ReportStore {

    /** The partial unique index of one open Report per reporter and target. */
    static final String OPEN_CONSTRAINT = "reports_open_uq";

    private static final String QUEUE_GROUP =
            "SELECT 'REPORT' AS kind, target_type, target_id, count(*) AS report_count,"
                    + " array_agg(DISTINCT reason) AS reasons, min(created_at) AS first_at FROM forum.reports"
                    + " WHERE status = 'OPEN'";
    /** FRM-14: Threads and Replies that wait for approval, as queue items without Reports. */
    private static final String PENDING_THREADS = "SELECT 'PENDING_APPROVAL' AS kind, 'THREAD' AS target_type,"
            + " id AS target_id, 0 AS report_count, NULL::VARCHAR[] AS reasons, created_at AS first_at"
            + " FROM forum.threads WHERE status = 'PENDING_APPROVAL' AND deleted_at IS NULL";

    private static final String PENDING_REPLIES = "SELECT 'PENDING_APPROVAL' AS kind, 'REPLY' AS target_type,"
            + " id AS target_id, 0 AS report_count, NULL::VARCHAR[] AS reasons, created_at AS first_at"
            + " FROM forum.replies WHERE status = 'PENDING_APPROVAL' AND deleted_at IS NULL";

    private final JdbcTemplate jdbc;

    JdbcReportStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insert(NewReport report) {
        var at = Timestamp.from(report.createdAt());
        var actor = report.reporterId().toString();
        try {
            jdbc.update(
                    "INSERT INTO forum.reports (id, created_at, updated_at, created_by, updated_by, target_type,"
                            + " target_id, reporter_id, reason, text, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
                            + " 'OPEN')",
                    report.id(),
                    at,
                    at,
                    actor,
                    actor,
                    report.targetType().name(),
                    report.targetId(),
                    report.reporterId(),
                    report.reason().name(),
                    report.text());
            return true;
        } catch (DuplicateKeyException duplicate) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
            if (message.contains(OPEN_CONSTRAINT)) {
                return false;
            }
            throw duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
        }
    }

    @Override
    public void markHidTarget(UUID reportId) {
        jdbc.update("UPDATE forum.reports SET hid_target = true WHERE id = ?", reportId);
    }

    @Override
    public Set<UUID> openReporters(ReportTargetType targetType, UUID targetId) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT reporter_id FROM forum.reports WHERE target_type = ? AND target_id = ? AND status = 'OPEN'",
                UUID.class,
                targetType.name(),
                targetId));
    }

    @Override
    public Filed filedSince(UUID reporterId, Instant since) {
        return jdbc.queryForObject(
                "SELECT count(*) AS filed, min(created_at) AS oldest FROM forum.reports WHERE reporter_id = ?"
                        + " AND created_at >= ?",
                (rs, row) -> new Filed(rs.getLong("filed"), instant(rs.getTimestamp("oldest"))),
                reporterId,
                Timestamp.from(since));
    }

    @Override
    public boolean anyFor(ReportTargetType targetType, UUID targetId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM forum.reports WHERE target_type = ? AND target_id = ?)",
                Boolean.class,
                targetType.name(),
                targetId));
    }

    @Override
    public List<ClosedReport> closeOpen(
            ReportTargetType targetType, UUID targetId, ReportDecision decision, UUID decidedBy, Instant at) {
        var now = Timestamp.from(at);
        return jdbc.query(
                "UPDATE forum.reports SET status = ?, decision = ?, decided_by = ?, decided_at = ?, updated_at = ?,"
                        + " updated_by = ? WHERE target_type = ? AND target_id = ? AND status = 'OPEN'"
                        + " RETURNING reporter_id, hid_target",
                (rs, row) -> new ClosedReport(rs.getObject("reporter_id", UUID.class), rs.getBoolean("hid_target")),
                decision.closingStatus().name(),
                decision.name(),
                decidedBy,
                now,
                now,
                decidedBy.toString(),
                targetType.name(),
                targetId);
    }

    @Override
    public List<QueueEntry> queue(QueueFilter filter, int page, int size) {
        var args = new ArrayList<Object>();
        var items = items(filter, args);
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                "SELECT q.kind, q.target_type, q.target_id, q.report_count, q.reasons, q.first_at,"
                        + " CASE q.target_type WHEN 'THREAD' THEN t.title WHEN 'REPLY' THEN left(p.body_text, 200)"
                        + " END AS snippet,"
                        + " CASE q.target_type WHEN 'THREAD' THEN t.author_id WHEN 'REPLY' THEN p.author_id END"
                        + " AS author_id,"
                        + " CASE q.target_type WHEN 'THREAD' THEN t.status = 'HIDDEN' WHEN 'REPLY' THEN p.status ="
                        + " 'HIDDEN' ELSE false END AS hidden"
                        + " FROM (" + items + " ORDER BY " + order(filter.sort(), "") + " LIMIT ? OFFSET ?) q"
                        + " LEFT JOIN forum.threads t ON q.target_type = 'THREAD' AND t.id = q.target_id"
                        + " LEFT JOIN forum.replies p ON q.target_type = 'REPLY' AND p.id = q.target_id"
                        + " ORDER BY " + order(filter.sort(), "q."),
                (rs, row) -> new QueueEntry(
                        QueueItemKind.valueOf(rs.getString("kind")),
                        ReportTargetType.valueOf(rs.getString("target_type")),
                        rs.getObject("target_id", UUID.class),
                        rs.getLong("report_count"),
                        reasons(rs),
                        rs.getTimestamp("first_at").toInstant(),
                        rs.getString("snippet"),
                        rs.getObject("author_id", UUID.class),
                        rs.getBoolean("hidden")),
                args.toArray());
    }

    @Override
    public long countQueue(QueueFilter filter) {
        var args = new ArrayList<Object>();
        var count =
                jdbc.queryForObject("SELECT count(*) FROM (" + items(filter, args) + ") g", Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public List<OpenReport> openReports(ReportTargetType targetType, UUID targetId) {
        return jdbc.query(
                "SELECT id, reporter_id, reason, text, created_at, hid_target FROM forum.reports"
                        + " WHERE target_type = ? AND target_id = ? AND status = 'OPEN' ORDER BY created_at, id",
                (rs, row) -> new OpenReport(
                        rs.getObject("id", UUID.class),
                        rs.getObject("reporter_id", UUID.class),
                        ReportReason.valueOf(rs.getString("reason")),
                        rs.getString("text"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getBoolean("hid_target")),
                targetType.name(),
                targetId);
    }

    @Override
    public Optional<ReportedContent> content(ReportTargetType targetType, UUID targetId) {
        var sql =
                switch (targetType) {
                    case THREAD ->
                        "SELECT t.id AS thread_id, t.number, t.slug, t.title, NULL::INT AS reply_number,"
                                + " t.first_body_html AS body_html, t.first_body_text AS body_text, t.author_id,"
                                + " t.status, t.deleted_at IS NOT NULL AS deleted, t.post_id IS NOT NULL AS discussion,"
                                + " t.status = 'VISIBLE' AND t.deleted_at IS NULL AS thread_visible,"
                                + " t.deleted_at IS NOT NULL AS thread_deleted, t.created_at"
                                + " FROM forum.threads t WHERE t.id = ?";
                    case REPLY ->
                        "SELECT t.id AS thread_id, t.number, t.slug, t.title, p.number AS reply_number,"
                                + " p.body_html, p.body_text, p.author_id, p.status, p.deleted_at IS NOT NULL AS deleted,"
                                + " false AS discussion, t.status = 'VISIBLE' AND t.deleted_at IS NULL AS thread_visible,"
                                + " t.deleted_at IS NOT NULL AS thread_deleted, p.created_at"
                                + " FROM forum.replies p JOIN forum.threads t ON t.id = p.thread_id WHERE p.id = ?";
                    case MEMBER -> null;
                };
        if (sql == null) {
            return Optional.empty();
        }
        return jdbc.query(sql, (rs, row) -> content(rs), targetId).stream().findFirst();
    }

    @Override
    public List<ExportedReport> filedBy(UUID reporterId) {
        return jdbc.query(
                "SELECT target_type, reason, text, status, created_at FROM forum.reports WHERE reporter_id = ?"
                        + " ORDER BY created_at, id",
                (rs, row) -> new ExportedReport(
                        ReportTargetType.valueOf(rs.getString("target_type")),
                        ReportReason.valueOf(rs.getString("reason")),
                        rs.getString("text"),
                        ReportStatus.valueOf(rs.getString("status")),
                        rs.getTimestamp("created_at").toInstant()),
                reporterId);
    }

    @Override
    public int deleteOpenOf(UUID reporterId) {
        return jdbc.update("DELETE FROM forum.reports WHERE reporter_id = ? AND status = 'OPEN'", reporterId);
    }

    @Override
    public Map<UUID, Long> upheldAgainst(Set<UUID> authorIds) {
        var result = new HashMap<UUID, Long>();
        if (authorIds.isEmpty()) {
            return result;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT author_id, count(*) AS upheld FROM (SELECT DISTINCT r.target_type, r.target_id,"
                                    + " r.decided_at, CASE r.target_type WHEN 'THREAD' THEN t.author_id"
                                    + " WHEN 'REPLY' THEN p.author_id ELSE r.target_id END AS author_id"
                                    + " FROM forum.reports r"
                                    + " LEFT JOIN forum.threads t ON r.target_type = 'THREAD' AND t.id = r.target_id"
                                    + " LEFT JOIN forum.replies p ON r.target_type = 'REPLY' AND p.id = r.target_id"
                                    + " WHERE r.status = 'UPHELD') d WHERE author_id = ANY (?) GROUP BY author_id");
                    statement.setArray(1, connection.createArrayOf("uuid", authorIds.toArray()));
                    return statement;
                },
                rs -> {
                    result.put(rs.getObject("author_id", UUID.class), rs.getLong("upheld"));
                });
        return result;
    }

    /**
     * The queue's items matching the filter as one {@code UNION ALL}, appending their parameters to {@code args}: the open
     * Reports grouped per target (kind {@code REPORT}) and, for every type but {@code MEMBER}, the posts that wait for
     * approval (FRM-14, kind {@code PENDING_APPROVAL}), which a {@code reason} or {@code minReports} filter leaves out
     * since they have no Reports. A filter no part can match gives the grouped part with {@code false}, so no rows.
     */
    private static String items(QueueFilter filter, List<Object> args) {
        var parts = new ArrayList<String>();
        var type = filter.targetType();
        if (filter.kind() == null || filter.kind() == QueueItemKind.REPORT) {
            parts.add(reported(filter, args));
        }
        var pending = (filter.kind() == null || filter.kind() == QueueItemKind.PENDING_APPROVAL)
                && filter.reason() == null
                && filter.minReports() == null;
        if (pending && (type == null || type == ReportTargetType.THREAD)) {
            parts.add(PENDING_THREADS + createdBetween(filter, args));
        }
        if (pending && (type == null || type == ReportTargetType.REPLY)) {
            parts.add(PENDING_REPLIES + createdBetween(filter, args));
        }
        if (parts.isEmpty()) {
            return QUEUE_GROUP + " AND false GROUP BY target_type, target_id";
        }
        return String.join(" UNION ALL ", parts);
    }

    /** The open Reports grouped per target, with the type in {@code WHERE} and the other filters in {@code HAVING}. */
    private static String reported(QueueFilter filter, List<Object> args) {
        var sql = new StringBuilder(QUEUE_GROUP);
        if (filter.targetType() != null) {
            sql.append(" AND target_type = ?");
            args.add(filter.targetType().name());
        }
        sql.append(" GROUP BY target_type, target_id");
        var having = new ArrayList<String>();
        if (filter.reason() != null) {
            having.add("bool_or(reason = ?)");
            args.add(filter.reason().name());
        }
        if (filter.minReports() != null) {
            having.add("count(*) >= ?");
            args.add(filter.minReports().longValue());
        }
        if (filter.from() != null) {
            having.add("min(created_at) >= ?");
            args.add(Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            having.add("min(created_at) < ?");
            args.add(Timestamp.from(filter.to()));
        }
        if (!having.isEmpty()) {
            sql.append(" HAVING ").append(String.join(" AND ", having));
        }
        return sql.toString();
    }

    /** The bounds on a pending post's creation, its time in the queue. */
    private static String createdBetween(QueueFilter filter, List<Object> args) {
        var sql = new StringBuilder();
        if (filter.from() != null) {
            sql.append(" AND created_at >= ?");
            args.add(Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND created_at < ?");
            args.add(Timestamp.from(filter.to()));
        }
        return sql.toString();
    }

    /** The queue's order, ties broken by kind, type and id so pages do not overlap. */
    private static String order(QueueFilter.QueueSort sort, String prefix) {
        var oldest = prefix + "first_at, " + prefix + "kind, " + prefix + "target_type, " + prefix + "target_id";
        return switch (sort) {
            case OLDEST -> oldest;
            case MOST_REPORTED -> prefix + "report_count DESC, " + oldest;
        };
    }

    private static List<ReportReason> reasons(ResultSet rs) throws SQLException {
        var array = rs.getArray("reasons");
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray())
                .map(value -> ReportReason.valueOf((String) value))
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private static ReportedContent content(ResultSet rs) throws SQLException {
        var replyNumber = rs.getObject("reply_number", Integer.class);
        return new ReportedContent(
                rs.getObject("thread_id", UUID.class),
                rs.getLong("number"),
                rs.getString("slug"),
                rs.getString("title"),
                replyNumber,
                rs.getString("body_html"),
                rs.getString("body_text"),
                rs.getObject("author_id", UUID.class),
                rs.getString("status"),
                rs.getBoolean("deleted"),
                rs.getBoolean("discussion"),
                rs.getBoolean("thread_visible"),
                rs.getBoolean("thread_deleted"),
                rs.getTimestamp("created_at").toInstant());
    }

    @Nullable
    private static Instant instant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
