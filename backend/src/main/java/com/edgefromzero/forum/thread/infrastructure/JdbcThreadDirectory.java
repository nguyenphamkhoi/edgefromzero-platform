package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.forum.facade.ThreadDirectory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@link ThreadDirectory} over {@code forum.threads}; every query keeps visible, not deleted Threads only. */
@Component
class JdbcThreadDirectory implements ThreadDirectory {

    private static final String SELECT = "SELECT t.id, t.number, t.slug, t.title, left(t.first_body_text, "
            + EXCERPT_MAX + ") AS excerpt, c.slug AS category_slug, t.created_at, t.reply_count"
            + " FROM forum.threads t JOIN forum.categories c ON c.id = t.category_id WHERE "
            + JdbcThreadStore.VISIBLE;

    private final JdbcTemplate jdbc;

    JdbcThreadDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ThreadSummary> byNumber(long number) {
        return jdbc.query(SELECT + " AND t.number = ?", (rs, row) -> summary(rs), number).stream()
                .findFirst();
    }

    @Override
    public Optional<ThreadSummary> byId(UUID id) {
        if (id == null) {
            return Optional.empty();
        }
        return jdbc.query(SELECT + " AND t.id = ?", (rs, row) -> summary(rs), id).stream()
                .findFirst();
    }

    private static ThreadSummary summary(ResultSet rs) throws SQLException {
        return new ThreadSummary(
                rs.getObject("id", UUID.class),
                rs.getLong("number"),
                rs.getString("slug"),
                rs.getString("title"),
                rs.getString("excerpt").strip(),
                rs.getString("category_slug"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getInt("reply_count"));
    }
}
