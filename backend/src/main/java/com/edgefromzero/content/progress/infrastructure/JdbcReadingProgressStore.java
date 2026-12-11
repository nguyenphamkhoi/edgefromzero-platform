package com.edgefromzero.content.progress.infrastructure;

import com.edgefromzero.content.progress.application.ReadingProgressExport.ExportedReadingProgress;
import com.edgefromzero.content.progress.application.ReadingProgressItem;
import com.edgefromzero.content.progress.application.ReadingProgressStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link ReadingProgressStore} over {@code content.reading_progress}. The list joins {@code posts} with
 * {@code status = 'PUBLISHED'}, so rows of a Post unpublished later stay stored but are not listed; a Series filter
 * joins {@code series_lessons}. Every statement names {@code user_id}.
 */
@Component
class JdbcReadingProgressStore implements ReadingProgressStore {

    private final JdbcTemplate jdbc;

    JdbcReadingProgressStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> statusOf(UUID postId) {
        return jdbc.queryForList("SELECT status FROM content.posts WHERE id = ?", String.class, postId).stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> findSeriesId(String slug) {
        return jdbc.queryForList("SELECT id FROM content.series WHERE slug = ?", UUID.class, slug).stream()
                .findFirst();
    }

    @Override
    public void mark(UUID member, UUID postId, Instant readAt) {
        jdbc.update(
                "INSERT INTO content.reading_progress (user_id, post_id, read_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT (user_id, post_id) DO NOTHING",
                member,
                postId,
                Timestamp.from(readAt));
    }

    @Override
    public void unmark(UUID member, UUID postId) {
        jdbc.update("DELETE FROM content.reading_progress WHERE user_id = ? AND post_id = ?", member, postId);
    }

    @Override
    public List<ReadingProgressItem> pageOf(UUID member, UUID seriesId, UUID postId, int page, int size) {
        var args = new ArrayList<Object>();
        var sql = "SELECT r.post_id, p.slug, r.read_at" + from(member, seriesId, postId, args)
                + " ORDER BY r.read_at DESC, r.post_id DESC LIMIT ? OFFSET ?";
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(
                sql,
                (rs, row) -> new ReadingProgressItem(
                        rs.getObject("post_id", UUID.class),
                        rs.getString("slug"),
                        rs.getTimestamp("read_at").toInstant()),
                args.toArray());
    }

    @Override
    public long countOf(UUID member, UUID seriesId, UUID postId) {
        var args = new ArrayList<Object>();
        var count = jdbc.queryForObject(
                "SELECT count(*)" + from(member, seriesId, postId, args), Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    /** The shared {@code FROM … WHERE} of the list and its count; adds the arguments in order. */
    private static String from(UUID member, UUID seriesId, UUID postId, List<Object> args) {
        var sql = new StringBuilder(" FROM content.reading_progress r"
                + " JOIN content.posts p ON p.id = r.post_id AND p.status = 'PUBLISHED'");
        if (seriesId != null) {
            sql.append(" JOIN content.series_lessons l ON l.post_id = r.post_id AND l.series_id = ?");
            args.add(seriesId);
        }
        sql.append(" WHERE r.user_id = ?");
        args.add(member);
        if (postId != null) {
            sql.append(" AND r.post_id = ?");
            args.add(postId);
        }
        return sql.toString();
    }

    @Override
    public List<ExportedReadingProgress> allOf(UUID member) {
        return jdbc.query(
                "SELECT p.slug, r.read_at FROM content.reading_progress r JOIN content.posts p ON p.id = r.post_id"
                        + " WHERE r.user_id = ? ORDER BY r.read_at, r.post_id",
                (rs, row) -> new ExportedReadingProgress(
                        rs.getString("slug"), rs.getTimestamp("read_at").toInstant()),
                member);
    }

    @Override
    public int deleteOf(UUID member) {
        return jdbc.update("DELETE FROM content.reading_progress WHERE user_id = ?", member);
    }
}
