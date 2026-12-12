package com.edgefromzero.forum.antispam.infrastructure;

import com.edgefromzero.forum.antispam.application.PostKind;
import com.edgefromzero.forum.antispam.application.PostingStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPostingStore implements PostingStore {

    private final JdbcTemplate jdbc;

    JdbcPostingStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Counted postedSince(UUID authorId, PostKind kind, Instant since) {
        var table = kind == PostKind.THREAD ? "forum.threads" : "forum.replies";
        return jdbc.queryForObject(
                "SELECT count(*) AS posted, min(created_at) AS oldest FROM " + table
                        + " WHERE author_id = ? AND created_at >= ?",
                (rs, row) -> new Counted(rs.getLong("posted"), instant(rs.getTimestamp("oldest"))),
                authorId,
                Timestamp.from(since));
    }

    @Override
    public Optional<PostState> find(PostKind kind, UUID id) {
        var sql = kind == PostKind.THREAD
                ? "SELECT t.id, t.id AS thread_id, t.author_id, t.status, t.deleted_at IS NOT NULL AS deleted,"
                        + " NULL::INT AS reply_number FROM forum.threads t WHERE t.id = ?"
                : "SELECT r.id, r.thread_id, r.author_id, r.status, r.deleted_at IS NOT NULL AS deleted,"
                        + " r.number AS reply_number FROM forum.replies r WHERE r.id = ?";
        return jdbc
                .query(
                        sql,
                        (rs, row) -> new PostState(
                                rs.getObject("id", UUID.class),
                                rs.getObject("thread_id", UUID.class),
                                rs.getObject("author_id", UUID.class),
                                rs.getString("status"),
                                rs.getBoolean("deleted"),
                                rs.getObject("reply_number", Integer.class)),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean approve(PostKind kind, UUID id, Instant at, String actor) {
        var now = Timestamp.from(at);
        if (kind == PostKind.THREAD) {
            return jdbc.update(
                            "UPDATE forum.threads SET status = 'VISIBLE', last_reply_at = ?, updated_at = ?,"
                                    + " updated_by = ? WHERE id = ? AND status = 'PENDING_APPROVAL'"
                                    + " AND deleted_at IS NULL",
                            now,
                            now,
                            actor,
                            id)
                    == 1;
        }
        return jdbc.update(
                        "UPDATE forum.replies SET status = 'VISIBLE', updated_at = ?, updated_by = ? WHERE id = ?"
                                + " AND status = 'PENDING_APPROVAL' AND deleted_at IS NULL",
                        now,
                        actor,
                        id)
                == 1;
    }

    @Override
    public boolean reject(PostKind kind, UUID id, Instant at, String actor) {
        var now = Timestamp.from(at);
        if (kind == PostKind.THREAD) {
            return jdbc.update(
                            "UPDATE forum.threads SET deleted_at = ?, updated_at = ?, updated_by = ? WHERE id = ?"
                                    + " AND status = 'PENDING_APPROVAL' AND deleted_at IS NULL",
                            now,
                            now,
                            actor,
                            id)
                    == 1;
        }
        return jdbc.update(
                        "UPDATE forum.replies SET deleted_at = ?, body_html = '', body_text = '', updated_at = ?,"
                                + " updated_by = ?, version = version + 1 WHERE id = ?"
                                + " AND status = 'PENDING_APPROVAL' AND deleted_at IS NULL",
                        now,
                        now,
                        actor,
                        id)
                == 1;
    }

    @Override
    public int hidePendingOf(UUID authorId, Instant at) {
        var now = Timestamp.from(at);
        var threads = jdbc.update(
                "UPDATE forum.threads SET status = 'HIDDEN', updated_at = ?, updated_by = 'system'"
                        + " WHERE author_id = ? AND status = 'PENDING_APPROVAL' AND deleted_at IS NULL",
                now,
                authorId);
        var replies = jdbc.update(
                "UPDATE forum.replies SET status = 'HIDDEN', updated_at = ?, updated_by = 'system'"
                        + " WHERE author_id = ? AND status = 'PENDING_APPROVAL' AND deleted_at IS NULL",
                now,
                authorId);
        return threads + replies;
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
