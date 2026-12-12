package com.edgefromzero.forum.report.infrastructure;

import com.edgefromzero.forum.report.application.HiddenContentStore;
import com.edgefromzero.forum.report.domain.ReportTargetType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Repository;

/**
 * ADM-04: hidden Threads and Replies as one {@code UNION ALL}, a page of it first, then the open Reports of that page's
 * rows. The search is {@code ILIKE} with {@code !} as the escape character.
 */
@Repository
class JdbcHiddenContentStore implements HiddenContentStore {

    private static final String THREADS =
            "SELECT 'THREAD' AS target_type, t.id AS target_id, t.number AS thread_number,"
                    + " NULL::INT AS reply_number, t.title AS snippet, t.author_id, t.updated_at AS hidden_since"
                    + " FROM forum.threads t WHERE t.status = 'HIDDEN' AND t.deleted_at IS NULL";
    private static final String REPLIES = "SELECT 'REPLY' AS target_type, p.id AS target_id, t.number AS thread_number,"
            + " p.number AS reply_number, left(p.body_text, 200) AS snippet, p.author_id, p.updated_at AS hidden_since"
            + " FROM forum.replies p JOIN forum.threads t ON t.id = p.thread_id"
            + " WHERE p.status = 'HIDDEN' AND p.deleted_at IS NULL AND t.deleted_at IS NULL";
    private static final String ORDER = "hidden_since DESC, target_type, target_id";

    private final JdbcTemplate jdbc;

    JdbcHiddenContentStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<HiddenEntry> hidden(@Nullable ReportTargetType targetType, @Nullable String q, int page, int size) {
        var args = new ArrayList<Object>();
        var items = items(targetType, q, args);
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                "SELECT h.target_type, h.target_id, h.thread_number, h.reply_number, h.snippet, h.author_id,"
                        + " h.hidden_since, (SELECT count(*) FROM forum.reports r WHERE r.target_type = h.target_type"
                        + " AND r.target_id = h.target_id AND r.status = 'OPEN') AS open_reports"
                        + " FROM (" + items + " ORDER BY " + ORDER + " LIMIT ? OFFSET ?) h"
                        + " ORDER BY h.hidden_since DESC, h.target_type, h.target_id",
                (rs, row) -> new HiddenEntry(
                        ReportTargetType.valueOf(rs.getString("target_type")),
                        rs.getObject("target_id", UUID.class),
                        rs.getLong("thread_number"),
                        rs.getObject("reply_number", Integer.class),
                        rs.getString("snippet"),
                        rs.getObject("author_id", UUID.class),
                        rs.getLong("open_reports"),
                        rs.getTimestamp("hidden_since").toInstant()),
                args.toArray());
    }

    @Override
    public long countHidden(@Nullable ReportTargetType targetType, @Nullable String q) {
        var args = new ArrayList<Object>();
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM (" + items(targetType, q, args) + ") h", Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    /** The Threads, the Replies or both, searched by {@code q} when given, appending the parameters to {@code args}. */
    private static String items(@Nullable ReportTargetType targetType, @Nullable String q, List<Object> args) {
        var pattern =
                q == null ? null : "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var parts = new ArrayList<String>();
        if (targetType == null || targetType == ReportTargetType.THREAD) {
            if (pattern == null) {
                parts.add(THREADS);
            } else {
                parts.add(THREADS + " AND (t.title ILIKE ? ESCAPE '!' OR t.first_body_text ILIKE ? ESCAPE '!')");
                args.add(pattern);
                args.add(pattern);
            }
        }
        if (targetType == null || targetType == ReportTargetType.REPLY) {
            if (pattern == null) {
                parts.add(REPLIES);
            } else {
                parts.add(REPLIES + " AND p.body_text ILIKE ? ESCAPE '!'");
                args.add(pattern);
            }
        }
        return String.join(" UNION ALL ", parts);
    }
}
