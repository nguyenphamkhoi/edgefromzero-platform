package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.forum.thread.application.AcceptedAnswerStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link AcceptedAnswerStore} over {@code forum.replies}, the forum's own schema. */
@Repository
class JdbcAcceptedAnswerStore implements AcceptedAnswerStore {

    private static final String SELECT = "SELECT r.id, r.thread_id, r.number, r.author_id, r.body_html, r.created_at,"
            + " (r.status = 'VISIBLE' AND r.deleted_at IS NULL) AS shown FROM forum.replies r";

    private final JdbcTemplate jdbc;

    JdbcAcceptedAnswerStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AnswerReply> findByNumber(UUID threadId, int number) {
        return jdbc
                .query(SELECT + " WHERE r.thread_id = ? AND r.number = ?", (rs, row) -> reply(rs), threadId, number)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AnswerReply> findById(UUID replyId) {
        return jdbc.query(SELECT + " WHERE r.id = ?", (rs, row) -> reply(rs), replyId).stream()
                .findFirst();
    }

    private static AnswerReply reply(ResultSet rs) throws SQLException {
        var shown = rs.getBoolean("shown");
        return new AnswerReply(
                rs.getObject("id", UUID.class),
                rs.getObject("thread_id", UUID.class),
                rs.getInt("number"),
                rs.getObject("author_id", UUID.class),
                shown ? rs.getString("body_html") : null,
                rs.getTimestamp("created_at").toInstant(),
                shown);
    }
}
