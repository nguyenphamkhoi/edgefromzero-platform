package com.edgefromzero.forum.history.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.history.application.RevisionStore;
import com.edgefromzero.forum.history.domain.Revision;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRevisionStore implements RevisionStore {

    private static final String SELECT = "SELECT thread_id, reply_id, revision, title, body_html, edited_by, created_at"
            + " FROM forum.reply_revisions";

    private final JdbcTemplate jdbc;

    JdbcRevisionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int appendFirstPost(UUID threadId, String title, String bodyHtml, UUID editedBy, Instant at) {
        return append(threadId, null, title, bodyHtml, editedBy, at, "thread_id = ? AND reply_id IS NULL", threadId);
    }

    @Override
    public int appendReply(UUID threadId, UUID replyId, String bodyHtml, UUID editedBy, Instant at) {
        return append(threadId, replyId, null, bodyHtml, editedBy, at, "reply_id = ?", replyId);
    }

    private int append(
            UUID threadId,
            UUID replyId,
            String title,
            String bodyHtml,
            UUID editedBy,
            Instant at,
            String post,
            UUID postId) {
        var when = Timestamp.from(at);
        var actor = editedBy.toString();
        var number = jdbc.queryForObject(
                "INSERT INTO forum.reply_revisions (id, created_at, updated_at, created_by, updated_by, thread_id,"
                        + " reply_id, revision, title, body_html, edited_by)"
                        + " SELECT ?, ?, ?, ?, ?, ?, CAST(? AS UUID), coalesce(max(revision), 0) + 1, CAST(? AS VARCHAR), ?, ?"
                        + " FROM forum.reply_revisions WHERE " + post + " RETURNING revision",
                Integer.class,
                Ids.newId(),
                when,
                when,
                actor,
                actor,
                threadId,
                replyId,
                title,
                bodyHtml,
                editedBy,
                postId);
        if (number == null) {
            throw new IllegalStateException("forum.reply_revisions answered no revision number");
        }
        return number;
    }

    @Override
    public int deleteOfReply(UUID replyId) {
        return jdbc.update("DELETE FROM forum.reply_revisions WHERE reply_id = ?", replyId);
    }

    @Override
    public List<Revision> pageOfFirstPost(UUID threadId, int page, int size) {
        return jdbc.query(
                SELECT + " WHERE thread_id = ? AND reply_id IS NULL ORDER BY revision DESC LIMIT ? OFFSET ?",
                (rs, row) -> revision(rs),
                threadId,
                size,
                (long) page * size);
    }

    @Override
    public long countOfFirstPost(UUID threadId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.reply_revisions WHERE thread_id = ? AND reply_id IS NULL",
                Long.class,
                threadId);
        return count == null ? 0 : count;
    }

    @Override
    public List<Revision> pageOfReply(UUID replyId, int page, int size) {
        return jdbc.query(
                SELECT + " WHERE reply_id = ? ORDER BY revision DESC LIMIT ? OFFSET ?",
                (rs, row) -> revision(rs),
                replyId,
                size,
                (long) page * size);
    }

    @Override
    public long countOfReply(UUID replyId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.reply_revisions WHERE reply_id = ?", Long.class, replyId);
        return count == null ? 0 : count;
    }

    private static Revision revision(ResultSet rs) throws SQLException {
        return new Revision(
                rs.getObject("thread_id", UUID.class),
                rs.getObject("reply_id", UUID.class),
                rs.getInt("revision"),
                rs.getString("title"),
                rs.getString("body_html"),
                rs.getObject("edited_by", UUID.class),
                rs.getTimestamp("created_at").toInstant());
    }
}
