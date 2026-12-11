package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.content.post.application.PostRevisionStore;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPostRevisionStore implements PostRevisionStore {

    private static final String COLUMNS =
            "post_id, number, reason, title, excerpt, body_html, review_comment, created_at, created_by";

    private final JdbcTemplate jdbc;

    JdbcPostRevisionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int append(Post post, RevisionReason reason, String actor, Instant at) {
        var content = post.content();
        var when = Timestamp.from(at);
        var number = jdbc.queryForObject(
                "INSERT INTO content.post_revisions (id, created_at, updated_at, created_by, updated_by, post_id,"
                        + " number, title, excerpt, body_html, reason)"
                        + " SELECT ?, ?, ?, ?, ?, ?, coalesce(max(number), 0) + 1, ?, ?, ?, ?"
                        + " FROM content.post_revisions WHERE post_id = ? RETURNING number",
                Integer.class,
                Ids.newId(),
                when,
                when,
                actor,
                actor,
                post.id(),
                content.title(),
                content.excerpt(),
                post.body().html(),
                reason.name(),
                post.id());
        return number == null ? 0 : number;
    }

    @Override
    public boolean commentNewestSubmit(UUID postId, String comment, String actor, Instant at) {
        return jdbc.update(
                        "UPDATE content.post_revisions SET review_comment = ?, updated_at = ?, updated_by = ?"
                                + " WHERE post_id = ? AND number = (SELECT max(number) FROM content.post_revisions"
                                + " WHERE post_id = ? AND reason = 'SUBMIT')",
                        comment,
                        Timestamp.from(at),
                        actor,
                        postId,
                        postId)
                == 1;
    }

    @Override
    public Optional<String> newestSubmitComment(UUID postId) {
        return jdbc
                .query(
                        "SELECT review_comment FROM content.post_revisions WHERE post_id = ? AND reason = 'SUBMIT'"
                                + " ORDER BY number DESC LIMIT 1",
                        (rs, row) -> rs.getString("review_comment"),
                        postId)
                .stream()
                .findFirst()
                .filter(comment -> comment != null);
    }

    @Override
    public List<Summary> page(UUID postId, int page, int size) {
        return jdbc.query(
                "SELECT number, reason, title, created_at, created_by, review_comment IS NOT NULL AS has_comment"
                        + " FROM content.post_revisions WHERE post_id = ? ORDER BY number DESC LIMIT ? OFFSET ?",
                (rs, row) -> new Summary(
                        rs.getInt("number"),
                        RevisionReason.valueOf(rs.getString("reason")),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("created_by"),
                        rs.getBoolean("has_comment")),
                postId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID postId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM content.post_revisions WHERE post_id = ?", Long.class, postId);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<PostRevision> find(UUID postId, int number) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM content.post_revisions WHERE post_id = ? AND number = ?",
                        (rs, row) -> revision(rs),
                        postId,
                        number)
                .stream()
                .findFirst();
    }

    @Override
    public int latestNumber(UUID postId) {
        var latest = jdbc.queryForObject(
                "SELECT coalesce(max(number), 0) FROM content.post_revisions WHERE post_id = ?", Integer.class, postId);
        return latest == null ? 0 : latest;
    }

    @Override
    public Optional<PostRevision> lastPublished(UUID postId) {
        // greatest() ignores NULLs; published_at is set on every Post whose first_published_at is.
        return jdbc
                .query(
                        "SELECT r.post_id, r.number, r.reason, r.title, r.excerpt, r.body_html, r.review_comment,"
                                + " r.created_at, r.created_by FROM content.post_revisions r"
                                + " JOIN content.posts p ON p.id = r.post_id"
                                + " WHERE r.post_id = ? AND p.first_published_at IS NOT NULL"
                                + " AND r.reason <> 'PREVIEW'"
                                + " AND r.created_at <= greatest(p.published_at, p.updated_content_at)"
                                + " ORDER BY r.number DESC LIMIT 1",
                        (rs, row) -> revision(rs),
                        postId)
                .stream()
                .findFirst();
    }

    @Override
    public Map<UUID, List<ExportedRevision>> ofAuthor(UUID userId) {
        var byPost = new LinkedHashMap<UUID, List<ExportedRevision>>();
        jdbc.query(
                "SELECT r.post_id, r.number, r.reason, r.title, r.excerpt, r.body_html, r.review_comment, r.created_at"
                        + " FROM content.post_revisions r JOIN content.posts p ON p.id = r.post_id"
                        + " WHERE p.author_id = ? ORDER BY r.post_id, r.number",
                rs -> {
                    byPost.computeIfAbsent(rs.getObject("post_id", UUID.class), id -> new ArrayList<>())
                            .add(new ExportedRevision(
                                    rs.getInt("number"),
                                    RevisionReason.valueOf(rs.getString("reason")),
                                    rs.getString("title"),
                                    rs.getString("excerpt"),
                                    rs.getString("body_html"),
                                    rs.getString("review_comment"),
                                    rs.getTimestamp("created_at").toInstant()));
                },
                userId);
        return byPost;
    }

    private static PostRevision revision(ResultSet rs) throws SQLException {
        return new PostRevision(
                rs.getObject("post_id", UUID.class),
                rs.getInt("number"),
                RevisionReason.valueOf(rs.getString("reason")),
                rs.getString("title"),
                rs.getString("excerpt"),
                rs.getString("body_html"),
                rs.getString("review_comment"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("created_by"));
    }
}
