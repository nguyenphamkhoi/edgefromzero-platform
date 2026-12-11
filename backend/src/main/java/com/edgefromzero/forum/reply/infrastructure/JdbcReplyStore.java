package com.edgefromzero.forum.reply.infrastructure;

import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.reply.domain.Reply;
import com.edgefromzero.forum.reply.domain.ReplyBody;
import com.edgefromzero.forum.reply.domain.ReplyStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReplyStore implements ReplyStore {

    private static final String SELECT = "SELECT r.id, r.thread_id, r.number, r.author_id, r.reply_to_id,"
            + " p.number AS reply_to_number, r.body_html, r.body_text, r.status, r.created_at, r.updated_at,"
            + " r.edited_at, r.deleted_at, r.version FROM forum.replies r"
            + " LEFT JOIN forum.replies p ON p.id = r.reply_to_id";

    private final JdbcTemplate jdbc;

    JdbcReplyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int nextNumber(UUID threadId) {
        var number = jdbc.queryForObject(
                "SELECT coalesce(max(r.number), 0) + 1 FROM forum.replies r WHERE r.thread_id = ?",
                Integer.class,
                threadId);
        return number == null ? 1 : number;
    }

    @Override
    public void insert(Reply reply, String actor) {
        var body = reply.body();
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, thread_id,"
                        + " number, author_id, reply_to_id, body_html, body_text, status, edited_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                reply.id(),
                Timestamp.from(reply.createdAt()),
                Timestamp.from(reply.updatedAt()),
                actor,
                actor,
                reply.version(),
                reply.threadId(),
                reply.number(),
                reply.authorId(),
                reply.replyToId(),
                body.html(),
                body.text(),
                reply.status().name(),
                timestamp(reply.editedAt()));
    }

    @Override
    public boolean update(Reply reply, long expectedVersion, String actor) {
        var body = reply.body();
        return jdbc.update(
                        "UPDATE forum.replies SET body_html = ?, body_text = ?, edited_at = ?, updated_at = ?,"
                                + " updated_by = ?, version = version + 1"
                                + " WHERE id = ? AND version = ? AND deleted_at IS NULL",
                        body.html(),
                        body.text(),
                        timestamp(reply.editedAt()),
                        Timestamp.from(reply.updatedAt()),
                        actor,
                        reply.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public boolean markDeleted(Reply reply, String actor) {
        return jdbc.update(
                        "UPDATE forum.replies SET deleted_at = ?, body_html = '', body_text = '', updated_at = ?,"
                                + " updated_by = ?, version = version + 1 WHERE id = ? AND deleted_at IS NULL",
                        Timestamp.from(reply.deletedAt()),
                        Timestamp.from(reply.updatedAt()),
                        actor,
                        reply.id())
                == 1;
    }

    @Override
    public Optional<Reply> findByNumber(UUID threadId, int number) {
        return jdbc
                .query(SELECT + " WHERE r.thread_id = ? AND r.number = ?", (rs, row) -> reply(rs), threadId, number)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Reply> findById(UUID id) {
        return jdbc.query(SELECT + " WHERE r.id = ?", (rs, row) -> reply(rs), id).stream()
                .findFirst();
    }

    @Override
    public void updateStatus(Reply reply, String actor) {
        jdbc.update(
                "UPDATE forum.replies SET status = ?, updated_at = ?, updated_by = ? WHERE id = ?",
                reply.status().name(),
                Timestamp.from(reply.updatedAt()),
                actor,
                reply.id());
    }

    @Override
    public List<Reply> listWithHidden(UUID threadId, int page, int size) {
        return jdbc.query(
                SELECT + " WHERE r.thread_id = ? AND r.status IN ('VISIBLE', 'HIDDEN') ORDER BY r.number"
                        + " LIMIT ? OFFSET ?",
                (rs, row) -> reply(rs),
                threadId,
                size,
                (long) page * size);
    }

    @Override
    public long countWithHidden(UUID threadId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.replies r WHERE r.thread_id = ? AND r.status IN ('VISIBLE', 'HIDDEN')",
                Long.class,
                threadId);
        return count == null ? 0 : count;
    }

    @Override
    public int countShown(UUID threadId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.replies r WHERE r.thread_id = ? AND r.status = 'VISIBLE'"
                        + " AND r.deleted_at IS NULL",
                Integer.class,
                threadId);
        return count == null ? 0 : count;
    }

    @Override
    public List<Reply> listVisible(UUID threadId, int page, int size) {
        return jdbc.query(
                SELECT + " WHERE r.thread_id = ? AND r.status = 'VISIBLE' ORDER BY r.number LIMIT ? OFFSET ?",
                (rs, row) -> reply(rs),
                threadId,
                size,
                (long) page * size);
    }

    @Override
    public long countVisible(UUID threadId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.replies r WHERE r.thread_id = ? AND r.status = 'VISIBLE'",
                Long.class,
                threadId);
        return count == null ? 0 : count;
    }

    @Override
    public List<Reply> listShownTo(UUID threadId, boolean moderator, UUID viewerId, int page, int size) {
        return jdbc.query(
                SELECT + " WHERE r.thread_id = ? AND " + shownTo(moderator) + " ORDER BY r.number LIMIT ? OFFSET ?",
                (rs, row) -> reply(rs),
                threadId,
                viewerId,
                size,
                (long) page * size);
    }

    @Override
    public long countShownTo(UUID threadId, boolean moderator, UUID viewerId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.replies r WHERE r.thread_id = ? AND " + shownTo(moderator),
                Long.class,
                threadId,
                viewerId);
        return count == null ? 0 : count;
    }

    /** The statuses a viewer sees; the one parameter is the viewer's id (their own pending Replies, FRM-14). */
    private static String shownTo(boolean moderator) {
        return "(r.status IN (" + (moderator ? "'VISIBLE', 'HIDDEN'" : "'VISIBLE'")
                + ") OR (r.status = 'PENDING_APPROVAL' AND r.author_id = ?))";
    }

    @Override
    public List<ExportedReply> authoredBy(UUID authorId) {
        return jdbc.query(
                "SELECT t.number AS thread_number, r.number, r.body_text, r.created_at FROM forum.replies r"
                        + " JOIN forum.threads t ON t.id = r.thread_id WHERE r.author_id = ? AND r.deleted_at IS NULL"
                        + " ORDER BY r.created_at, t.number, r.number",
                (rs, row) -> new ExportedReply(
                        rs.getLong("thread_number"),
                        rs.getInt("number"),
                        rs.getString("body_text"),
                        rs.getTimestamp("created_at").toInstant()),
                authorId);
    }

    private static Reply reply(ResultSet rs) throws SQLException {
        var deletedAt = instant(rs.getTimestamp("deleted_at"));
        var body = deletedAt == null ? new ReplyBody(rs.getString("body_html"), rs.getString("body_text")) : null;
        return new Reply(
                rs.getObject("id", UUID.class),
                rs.getObject("thread_id", UUID.class),
                rs.getInt("number"),
                rs.getObject("author_id", UUID.class),
                rs.getObject("reply_to_id", UUID.class),
                rs.getObject("reply_to_number", Integer.class),
                body,
                ReplyStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                instant(rs.getTimestamp("edited_at")),
                deletedAt,
                rs.getLong("version"));
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
