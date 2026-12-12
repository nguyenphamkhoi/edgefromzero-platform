package com.edgefromzero.content.review.infrastructure;

import com.edgefromzero.content.review.application.ReviewQueueStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReviewQueueStore implements ReviewQueueStore {

    private final JdbcTemplate jdbc;

    JdbcReviewQueueStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<QueueRow> page(int page, int size) {
        // One query per page: the newest SUBMIT Revision of each Post joins laterally (no N+1).
        return jdbc.query(
                "SELECT p.id, p.title, p.kind, p.excerpt, p.author_id, p.first_published_at IS NOT NULL AS republication,"
                        + " s.number AS revision_number, coalesce(s.created_at, p.updated_at) AS submitted_at"
                        + " FROM content.posts p"
                        + " LEFT JOIN LATERAL (SELECT r.number, r.created_at FROM content.post_revisions r"
                        + " WHERE r.post_id = p.id AND r.reason = 'SUBMIT' ORDER BY r.number DESC LIMIT 1) s ON true"
                        + " WHERE p.status = 'IN_REVIEW' ORDER BY submitted_at, p.id LIMIT ? OFFSET ?",
                (rs, row) -> new QueueRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("title"),
                        rs.getString("kind"),
                        rs.getString("excerpt"),
                        rs.getObject("author_id", UUID.class),
                        rs.getTimestamp("submitted_at").toInstant(),
                        rs.getObject("revision_number", Integer.class),
                        rs.getBoolean("republication")),
                size,
                (long) page * size);
    }

    @Override
    public long count() {
        var count = jdbc.queryForObject("SELECT count(*) FROM content.posts WHERE status = 'IN_REVIEW'", Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Submission> newestSubmission(UUID postId) {
        return jdbc
                .query(
                        "SELECT number, created_at FROM content.post_revisions WHERE post_id = ? AND reason = 'SUBMIT'"
                                + " ORDER BY number DESC LIMIT 1",
                        (rs, row) -> new Submission(
                                rs.getInt("number"),
                                rs.getTimestamp("created_at").toInstant()),
                        postId)
                .stream()
                .findFirst();
    }
}
