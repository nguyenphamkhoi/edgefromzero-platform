package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.SlugTakenException;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.domain.PostKind;
import com.edgefromzero.content.post.domain.PostStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPostStore implements PostStore {

    static final String SLUG_CONSTRAINT = "posts_slug_uq";

    private static final String META_COLUMNS = "id, slug, title, excerpt, kind, error_text, status, author_id,"
            + " published_at, scheduled_at, first_published_at, slug_frozen, updated_content_at, youtube_id, repo_ref,"
            + " cover_key, cover_alt, created_at, updated_at, version";

    private final JdbcTemplate jdbc;

    JdbcPostStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Post> findById(UUID id) {
        return jdbc
                .query(
                        "SELECT " + META_COLUMNS + ", body_html, body_text FROM content.posts WHERE id = ?",
                        (rs, row) -> post(rs, new PostBody(rs.getString("body_html"), rs.getString("body_text"))),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public boolean reachableBy(UUID postId, UUID editorId, boolean seesAll) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.posts WHERE id = ? AND (? OR author_id = ?))",
                Boolean.class,
                postId,
                seesAll,
                editorId));
    }

    @Override
    public boolean slugTaken(String slug, UUID exceptPostId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.posts WHERE slug = ? AND id IS DISTINCT FROM ?)",
                Boolean.class,
                slug,
                exceptPostId));
    }

    @Override
    public boolean slugUnavailable(String slug, UUID exceptPostId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.posts WHERE slug = ? AND id IS DISTINCT FROM ?)"
                        + " OR EXISTS (SELECT 1 FROM content.redirects WHERE from_path = '/posts/' || ? || '/')",
                Boolean.class,
                slug,
                exceptPostId,
                slug));
    }

    @Override
    public void insert(Post post, String actor) {
        var content = post.content();
        try {
            jdbc.update(
                    "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                            + " excerpt, kind, error_text, body_html, body_text, status, author_id, youtube_id,"
                            + " repo_ref, cover_key, cover_alt, slug_frozen)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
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
                    content.youtubeId(),
                    content.repoRef(),
                    content.coverKey(),
                    content.coverAlt(),
                    post.slugFrozen());
        } catch (DuplicateKeyException duplicate) {
            throw slugTakenOr(duplicate);
        }
    }

    @Override
    public boolean update(Post post, long expectedVersion, String actor) {
        var content = post.content();
        try {
            return jdbc.update(
                            "UPDATE content.posts SET slug = ?, title = ?, excerpt = ?, kind = ?, error_text = ?,"
                                    + " body_html = ?, body_text = ?, youtube_id = ?, repo_ref = ?, cover_key = ?,"
                                    + " cover_alt = ?, updated_content_at = ?, updated_at = ?, updated_by = ?,"
                                    + " version = version + 1 WHERE id = ? AND version = ?",
                            post.slug(),
                            content.title(),
                            content.excerpt(),
                            content.kind().value(),
                            content.errorText(),
                            post.body().html(),
                            post.body().text(),
                            content.youtubeId(),
                            content.repoRef(),
                            content.coverKey(),
                            content.coverAlt(),
                            timestamp(post.updatedContentAt()),
                            Timestamp.from(post.updatedAt()),
                            actor,
                            post.id(),
                            expectedVersion)
                    == 1;
        } catch (DuplicateKeyException duplicate) {
            throw slugTakenOr(duplicate);
        }
    }

    @Override
    public boolean updateStatus(Post post, long expectedVersion, String actor) {
        return jdbc.update(
                        "UPDATE content.posts SET status = ?, published_at = ?, scheduled_at = ?, first_published_at = ?,"
                                + " slug_frozen = ?, updated_at = ?, updated_by = ?, version = version + 1"
                                + " WHERE id = ? AND version = ?",
                        post.status().name(),
                        timestamp(post.publishedAt()),
                        timestamp(post.scheduledAt()),
                        timestamp(post.firstPublishedAt()),
                        post.slugFrozen(),
                        Timestamp.from(post.updatedAt()),
                        actor,
                        post.id(),
                        expectedVersion)
                == 1;
    }

    @Override
    public List<UUID> dueScheduled(Instant now, int limit) {
        return jdbc.queryForList(
                "SELECT id FROM content.posts WHERE status = 'SCHEDULED' AND scheduled_at <= ?"
                        + " ORDER BY scheduled_at, id LIMIT ?",
                UUID.class,
                Timestamp.from(now),
                limit);
    }

    @Override
    public List<Post> search(Filter filter, int page, int size) {
        var where = new ArrayList<Object>();
        var sql = "SELECT " + META_COLUMNS + " FROM content.posts" + where(filter, where)
                + " ORDER BY updated_at DESC, id DESC LIMIT ? OFFSET ?";
        where.add(size);
        where.add((long) page * size);
        return jdbc.query(sql, (rs, row) -> post(rs, new PostBody("", "")), where.toArray());
    }

    @Override
    public long count(Filter filter) {
        var where = new ArrayList<Object>();
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM content.posts" + where(filter, where), Long.class, where.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public List<Post> published(int page, int size) {
        return jdbc.query(
                "SELECT " + META_COLUMNS + ", body_text FROM content.posts WHERE status = 'PUBLISHED'"
                        + " ORDER BY published_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, row) -> post(rs, new PostBody("", rs.getString("body_text"))),
                size,
                (long) page * size);
    }

    @Override
    public long countPublished() {
        var count = jdbc.queryForObject("SELECT count(*) FROM content.posts WHERE status = 'PUBLISHED'", Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Post> findPublishedBySlug(String slug) {
        return jdbc
                .query(
                        "SELECT " + META_COLUMNS + ", body_html, body_text FROM content.posts"
                                + " WHERE slug = ? AND status = 'PUBLISHED'",
                        (rs, row) -> post(rs, new PostBody(rs.getString("body_html"), rs.getString("body_text"))),
                        slug)
                .stream()
                .findFirst();
    }

    @Override
    public int clearAuthor(UUID userId) {
        return jdbc.update("UPDATE content.posts SET author_id = NULL WHERE author_id = ?", userId);
    }

    @Override
    public List<ExportedPost> authoredBy(UUID userId) {
        return jdbc.query(
                "SELECT id, slug, title, excerpt, kind, body_html, status, created_at, updated_at, published_at,"
                        + " first_published_at FROM content.posts WHERE author_id = ? ORDER BY created_at, id",
                (rs, row) -> new ExportedPost(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("title"),
                        rs.getString("excerpt"),
                        rs.getString("kind"),
                        rs.getString("body_html"),
                        PostStatus.valueOf(rs.getString("status")),
                        instant(rs, "created_at"),
                        instant(rs, "updated_at"),
                        instant(rs, "published_at"),
                        instant(rs, "first_published_at"),
                        List.of()),
                userId);
    }

    // CMS-05: the Topic page and the Gotchas list. The Topic filter is a semi-join, so the Posts' own columns stay
    // unqualified and a Post is listed once.
    private static final String IN_TOPIC = " FROM content.posts WHERE status = 'PUBLISHED'"
            + " AND id IN (SELECT post_id FROM content.post_topics WHERE topic_id = ?)";
    private static final String GOTCHAS = " FROM content.posts WHERE kind = 'gotcha' AND status = 'PUBLISHED'";

    @Override
    public List<Post> publishedInTopic(UUID topicId, int page, int size) {
        return jdbc.query(
                "SELECT " + META_COLUMNS + ", body_text" + IN_TOPIC + " ORDER BY published_at DESC, id DESC"
                        + " LIMIT ? OFFSET ?",
                (rs, row) -> post(rs, new PostBody("", rs.getString("body_text"))),
                topicId,
                size,
                (long) page * size);
    }

    @Override
    public long countPublishedInTopic(UUID topicId) {
        var count = jdbc.queryForObject("SELECT count(*)" + IN_TOPIC, Long.class, topicId);
        return count == null ? 0 : count;
    }

    @Override
    public List<Post> publishedGotchas(int page, int size) {
        return jdbc.query(
                "SELECT " + META_COLUMNS + GOTCHAS + " ORDER BY published_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, row) -> post(rs, new PostBody("", "")),
                size,
                (long) page * size);
    }

    @Override
    public long countPublishedGotchas() {
        var count = jdbc.queryForObject("SELECT count(*)" + GOTCHAS, Long.class);
        return count == null ? 0 : count;
    }

    private static String where(Filter filter, List<Object> args) {
        var conditions = new ArrayList<String>();
        if (filter.authorId() != null) {
            conditions.add("author_id = ?");
            args.add(filter.authorId());
        }
        if (filter.status() != null) {
            conditions.add("status = ?");
            args.add(filter.status().name());
        }
        if (filter.titleContains() != null) {
            conditions.add("title ILIKE ? ESCAPE '\\'");
            args.add("%" + escapeLike(filter.titleContains()) + "%");
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static RuntimeException slugTakenOr(DuplicateKeyException duplicate) {
        var message = String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
        if (message.contains(SLUG_CONSTRAINT)) {
            return new SlugTakenException(duplicate);
        }
        return duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }

    private static Post post(ResultSet rs, PostBody body) throws SQLException {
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
                body,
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
