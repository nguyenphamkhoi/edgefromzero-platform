package com.edgefromzero.content.importing.infrastructure;

import com.edgefromzero.content.importing.application.ImportStore;
import com.edgefromzero.content.post.application.SlugTakenException;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostKind;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcImportStore implements ImportStore {

    private static final String SLUG_CONSTRAINT = "posts_slug_uq";
    private static final String COLUMNS = "id, slug, title, excerpt, kind, error_text, status, author_id, published_at,"
            + " scheduled_at, first_published_at, slug_frozen, updated_content_at, youtube_id, repo_ref, cover_key,"
            + " cover_alt, created_at, updated_at, version, body_html, body_text, source_hash";

    private final JdbcTemplate jdbc;

    JdbcImportStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ImportedPost> findBySlug(String slug) {
        return jdbc
                .query(
                        "SELECT " + COLUMNS + " FROM content.posts WHERE slug = ?",
                        (rs, row) -> new ImportedPost(post(rs), rs.getString("source_hash")),
                        slug)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<PostRevision> newestImport(UUID postId) {
        return jdbc
                .query(
                        "SELECT post_id, number, reason, title, excerpt, body_html, review_comment, created_at,"
                                + " created_by FROM content.post_revisions WHERE post_id = ? AND reason = 'IMPORT'"
                                + " ORDER BY number DESC LIMIT 1",
                        (rs, row) -> new PostRevision(
                                rs.getObject("post_id", UUID.class),
                                rs.getInt("number"),
                                RevisionReason.valueOf(rs.getString("reason")),
                                rs.getString("title"),
                                rs.getString("excerpt"),
                                rs.getString("body_html"),
                                rs.getString("review_comment"),
                                rs.getTimestamp("created_at").toInstant(),
                                rs.getString("created_by")),
                        postId)
                .stream()
                .findFirst();
    }

    @Override
    public void insert(Post post, String sourceHash, String actor) {
        var content = post.content();
        try {
            jdbc.update(
                    "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                            + " excerpt, kind, error_text, body_html, body_text, status, author_id, published_at,"
                            + " scheduled_at, first_published_at, slug_frozen, updated_content_at, youtube_id, repo_ref,"
                            + " cover_key, cover_alt, source_hash)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    post.id(),
                    Timestamp.from(post.createdAt()),
                    Timestamp.from(post.updatedAt()),
                    actor,
                    actor,
                    post.version(),
                    post.slug(),
                    content.title(),
                    content.excerpt(),
                    content.kind().value(),
                    content.errorText(),
                    post.body().html(),
                    post.body().text(),
                    post.status().name(),
                    post.authorId(),
                    timestamp(post.publishedAt()),
                    timestamp(post.scheduledAt()),
                    timestamp(post.firstPublishedAt()),
                    post.slugFrozen(),
                    timestamp(post.updatedContentAt()),
                    content.youtubeId(),
                    content.repoRef(),
                    content.coverKey(),
                    content.coverAlt(),
                    sourceHash);
        } catch (DuplicateKeyException duplicate) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
            if (message.contains(SLUG_CONSTRAINT)) {
                throw new SlugTakenException(duplicate);
            }
            throw duplicate;
        }
    }

    @Override
    public boolean update(Post post, long expectedVersion, String sourceHash, String actor) {
        var content = post.content();
        return jdbc.update(
                        "UPDATE content.posts SET title = ?, excerpt = ?, kind = ?, error_text = ?, body_html = ?,"
                                + " body_text = ?, status = ?, published_at = ?, scheduled_at = ?,"
                                + " first_published_at = ?, slug_frozen = ?, updated_content_at = ?, youtube_id = ?,"
                                + " repo_ref = ?, cover_key = ?, cover_alt = ?, source_hash = ?, updated_at = ?,"
                                + " updated_by = ?, version = version + 1 WHERE id = ? AND version = ?",
                        content.title(),
                        content.excerpt(),
                        content.kind().value(),
                        content.errorText(),
                        post.body().html(),
                        post.body().text(),
                        post.status().name(),
                        timestamp(post.publishedAt()),
                        timestamp(post.scheduledAt()),
                        timestamp(post.firstPublishedAt()),
                        post.slugFrozen(),
                        timestamp(post.updatedContentAt()),
                        content.youtubeId(),
                        content.repoRef(),
                        content.coverKey(),
                        content.coverAlt(),
                        sourceHash,
                        Timestamp.from(post.updatedAt()),
                        actor,
                        post.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public Optional<PostLesson> lessonOf(UUID postId) {
        return jdbc
                .query(
                        "SELECT l.series_id, l.post_id, l.position, l.source_position, l.source_date, l.created_at,"
                                + " p.slug FROM content.series_lessons l JOIN content.posts p ON p.id = l.post_id"
                                + " WHERE l.post_id = ?",
                        (rs, row) -> new PostLesson(rs.getObject("series_id", UUID.class), lesson(rs)),
                        postId)
                .stream()
                .findFirst();
    }

    @Override
    public List<LessonSource> lessons(UUID seriesId) {
        return jdbc.query(
                "SELECT l.post_id, l.position, l.source_position, l.source_date, l.created_at, p.slug"
                        + " FROM content.series_lessons l JOIN content.posts p ON p.id = l.post_id"
                        + " WHERE l.series_id = ? ORDER BY l.position",
                (rs, row) -> lesson(rs),
                seriesId);
    }

    /** Deletes the Series' Lesson rows and inserts the list again; the deferred position constraint waits for commit. */
    @Override
    public void saveLessons(UUID seriesId, List<LessonSource> ordered, String actor, Instant at) {
        jdbc.update("DELETE FROM content.series_lessons WHERE series_id = ?", seriesId);
        for (int i = 0; i < ordered.size(); i++) {
            var lesson = ordered.get(i);
            jdbc.update(
                    "INSERT INTO content.series_lessons (series_id, post_id, position, created_at, source_position,"
                            + " source_date) VALUES (?, ?, ?, ?, ?, ?)",
                    seriesId,
                    lesson.postId(),
                    i + 1,
                    Timestamp.from(lesson.createdAt()),
                    lesson.sourcePosition(),
                    timestamp(lesson.sourceDate()));
        }
        jdbc.update(
                "UPDATE content.series SET updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                Timestamp.from(at),
                actor,
                seriesId);
    }

    private static LessonSource lesson(ResultSet rs) throws SQLException {
        var position = rs.getObject("source_position", Integer.class);
        return new LessonSource(
                rs.getObject("post_id", UUID.class),
                rs.getInt("position"),
                position,
                instant(rs, "source_date"),
                rs.getString("slug"),
                instant(rs, "created_at"));
    }

    private static Post post(ResultSet rs) throws SQLException {
        var content = new PostContent(
                rs.getString("title"),
                rs.getString("excerpt"),
                PostKind.of(rs.getString("kind")),
                rs.getString("error_text"),
                rs.getString("youtube_id"),
                rs.getString("repo_ref"),
                rs.getString("cover_key"),
                rs.getString("cover_alt"));
        return new Post(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                content,
                new PostBody(rs.getString("body_html"), rs.getString("body_text")),
                PostStatus.valueOf(rs.getString("status")),
                rs.getObject("author_id", UUID.class),
                instant(rs, "published_at"),
                instant(rs, "scheduled_at"),
                instant(rs, "first_published_at"),
                rs.getBoolean("slug_frozen"),
                instant(rs, "updated_content_at"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                rs.getLong("version"));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
