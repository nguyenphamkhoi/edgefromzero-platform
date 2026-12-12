package com.edgefromzero.content.series.infrastructure;

import com.edgefromzero.content.post.domain.PostStatus;
import com.edgefromzero.content.series.application.PostInOtherSeriesException;
import com.edgefromzero.content.series.application.SeriesSlugTakenException;
import com.edgefromzero.content.series.application.SeriesStore;
import com.edgefromzero.content.series.domain.Lesson;
import com.edgefromzero.content.series.domain.Series;
import com.edgefromzero.content.series.domain.SeriesStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSeriesStore implements SeriesStore {

    private static final String COLUMNS = "id, slug, title, description, status, created_at, updated_at, version";
    private static final String SLUG_CONSTRAINT = "series_slug_uq";
    private static final String POST_CONSTRAINT = "series_lessons_post_uq";

    private final JdbcTemplate jdbc;

    JdbcSeriesStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Series> findById(UUID id) {
        return one("SELECT " + COLUMNS + " FROM content.series WHERE id = ?", id);
    }

    @Override
    public Optional<Series> lockById(UUID id) {
        return one("SELECT " + COLUMNS + " FROM content.series WHERE id = ? FOR UPDATE", id);
    }

    @Override
    public Optional<Series> findBySlug(String slug) {
        return one("SELECT " + COLUMNS + " FROM content.series WHERE slug = ?", slug);
    }

    @Override
    public Optional<UUID> seriesOfPost(UUID postId) {
        return jdbc
                .queryForList("SELECT series_id FROM content.series_lessons WHERE post_id = ?", UUID.class, postId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean slugTaken(String slug) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM content.series WHERE slug = ?)", Boolean.class, slug));
    }

    @Override
    public void insert(Series series, String actor) {
        try {
            jdbc.update(
                    "INSERT INTO content.series (id, created_at, updated_at, created_by, updated_by, version, slug,"
                            + " title, description, status) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?)",
                    series.id(),
                    Timestamp.from(series.createdAt()),
                    Timestamp.from(series.updatedAt()),
                    actor,
                    actor,
                    series.slug(),
                    series.title(),
                    series.description(),
                    series.status().value());
        } catch (DuplicateKeyException duplicate) {
            if (message(duplicate).contains(SLUG_CONSTRAINT)) {
                throw new SeriesSlugTakenException(duplicate);
            }
            throw duplicate;
        }
    }

    @Override
    public void update(Series series, String actor) {
        jdbc.update(
                "UPDATE content.series SET title = ?, description = ?, status = ?, updated_at = ?, updated_by = ?,"
                        + " version = version + 1 WHERE id = ?",
                series.title(),
                series.description(),
                series.status().value(),
                Timestamp.from(series.updatedAt()),
                actor,
                series.id());
    }

    /**
     * Deletes the Lesson rows the list no longer holds and writes the position of every other; a kept row keeps its
     * MIG-01 source place. The deferred position constraint is checked at the commit, the Post constraint at once.
     */
    @Override
    public void saveLessons(Series series, String actor) {
        var lessons = series.lessons();
        var postIds = lessons.stream().map(Lesson::postId).toArray(UUID[]::new);
        jdbc.update("DELETE FROM content.series_lessons WHERE series_id = ? AND NOT (post_id = ANY (?))", ps -> {
            ps.setObject(1, series.id());
            ps.setArray(2, ps.getConnection().createArrayOf("uuid", postIds));
        });
        try {
            for (int i = 0; i < lessons.size(); i++) {
                var lesson = lessons.get(i);
                jdbc.update(
                        "INSERT INTO content.series_lessons (series_id, post_id, position, created_at)"
                                + " VALUES (?, ?, ?, ?)"
                                + " ON CONFLICT (series_id, post_id) DO UPDATE SET position = EXCLUDED.position",
                        series.id(),
                        lesson.postId(),
                        i + 1,
                        Timestamp.from(lesson.createdAt()));
            }
        } catch (DuplicateKeyException duplicate) {
            if (message(duplicate).contains(POST_CONSTRAINT)) {
                throw new PostInOtherSeriesException(duplicate);
            }
            throw duplicate;
        }
        jdbc.update(
                "UPDATE content.series SET updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                Timestamp.from(series.updatedAt()),
                actor,
                series.id());
    }

    @Override
    public void delete(UUID id) {
        jdbc.update("DELETE FROM content.series WHERE id = ?", id);
    }

    @Override
    public List<ListRow> page(int page, int size) {
        return jdbc.query(
                "SELECT s.id, s.slug, s.title, s.status,"
                        + " (SELECT count(*) FROM content.series_lessons l WHERE l.series_id = s.id) AS lesson_count"
                        + " FROM content.series s ORDER BY s.title, s.id LIMIT ? OFFSET ?",
                (rs, row) -> new ListRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("title"),
                        SeriesStatus.of(rs.getString("status")),
                        rs.getInt("lesson_count")),
                size,
                (long) page * size);
    }

    @Override
    public long count() {
        var count = jdbc.queryForObject("SELECT count(*) FROM content.series", Long.class);
        return count == null ? 0 : count;
    }

    @Override
    public List<LessonRow> lessonsOf(UUID seriesId) {
        return jdbc.query(
                "SELECT l.position, p.id, p.slug, p.title, p.status FROM content.series_lessons l"
                        + " JOIN content.posts p ON p.id = l.post_id WHERE l.series_id = ? ORDER BY l.position",
                (rs, row) -> new LessonRow(
                        rs.getInt("position"),
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("title"),
                        PostStatus.valueOf(rs.getString("status"))),
                seriesId);
    }

    @Override
    public List<PublishedLessonRow> publishedLessons(UUID seriesId) {
        return jdbc.query(
                "SELECT p.id, p.slug, p.title, p.kind, p.error_text, p.excerpt, p.published_at, p.body_text"
                        + " FROM content.series_lessons l JOIN content.posts p ON p.id = l.post_id"
                        + " WHERE l.series_id = ? AND p.status = 'PUBLISHED' ORDER BY l.position",
                (rs, row) -> new PublishedLessonRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("title"),
                        rs.getString("kind"),
                        rs.getString("error_text"),
                        rs.getString("excerpt"),
                        rs.getTimestamp("published_at").toInstant(),
                        rs.getString("body_text")),
                seriesId);
    }

    @Override
    public List<NavRow> publishedLessonsAround(UUID postId) {
        return jdbc.query(
                "SELECT s.slug AS series_slug, s.title AS series_title, p.id, p.slug, p.title"
                        + " FROM content.series_lessons mine"
                        + " JOIN content.series s ON s.id = mine.series_id"
                        + " JOIN content.series_lessons l ON l.series_id = mine.series_id"
                        + " JOIN content.posts p ON p.id = l.post_id AND p.status = 'PUBLISHED'"
                        + " WHERE mine.post_id = ? ORDER BY l.position",
                (rs, row) -> new NavRow(
                        rs.getString("series_slug"),
                        rs.getString("series_title"),
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("title")),
                postId);
    }

    private Optional<Series> one(String sql, Object key) {
        var rows = jdbc.query(sql, (rs, row) -> series(rs), key);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        var found = rows.get(0);
        var lessons = jdbc.query(
                "SELECT post_id, created_at FROM content.series_lessons WHERE series_id = ? ORDER BY position",
                (rs, row) -> new Lesson(
                        rs.getObject("post_id", UUID.class),
                        rs.getTimestamp("created_at").toInstant()),
                found.id());
        return Optional.of(new Series(
                found.id(),
                found.slug(),
                found.title(),
                found.description(),
                found.status(),
                lessons,
                found.createdAt(),
                found.updatedAt(),
                found.version()));
    }

    private static Series series(ResultSet rs) throws SQLException {
        return new Series(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("title"),
                rs.getString("description"),
                SeriesStatus.of(rs.getString("status")),
                List.of(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("version"));
    }

    private static String message(DuplicateKeyException duplicate) {
        return String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
    }
}
