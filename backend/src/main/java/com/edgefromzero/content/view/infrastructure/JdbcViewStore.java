package com.edgefromzero.content.view.infrastructure;

import com.edgefromzero.content.view.application.ViewStore;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** {@link ViewStore} over {@code content.post_views_raw}, {@code content.post_views_daily} and {@code view_salts}. */
@Component
class JdbcViewStore implements ViewStore {

    /**
     * One batch of the roll-up in one statement: the oldest raw rows of earlier days are deleted (locked rows of a
     * concurrent run skipped), their counts grouped by Post and day and added to the daily totals; the result is the
     * number of raw rows moved. A data-modifying {@code WITH} part runs once whether or not it is read.
     */
    private static final String ROLL_UP = """
            WITH picked AS (
                SELECT post_id, day, visitor_hash FROM content.post_views_raw
                WHERE day < ? ORDER BY day LIMIT ? FOR UPDATE SKIP LOCKED
            ), moved AS (
                DELETE FROM content.post_views_raw r USING picked p
                WHERE r.post_id = p.post_id AND r.day = p.day AND r.visitor_hash = p.visitor_hash
                RETURNING r.post_id, r.day
            ), added AS (
                INSERT INTO content.post_views_daily (post_id, day, views)
                SELECT post_id, day, count(*) FROM moved GROUP BY post_id, day
                ON CONFLICT (post_id, day) DO UPDATE SET views = content.post_views_daily.views + excluded.views
                RETURNING 1
            )
            SELECT count(*) FROM moved
            """;

    private static final String TOTALS = """
            SELECT post_id, sum(views) AS views FROM (
                SELECT post_id, views FROM content.post_views_daily WHERE post_id = ANY (?)
                UNION ALL
                SELECT post_id, 1 FROM content.post_views_raw WHERE post_id = ANY (?)
            ) v GROUP BY post_id
            """;

    private static final String BETWEEN = """
            SELECT (SELECT coalesce(sum(views), 0) FROM content.post_views_daily WHERE day BETWEEN ? AND ?)
                 + (SELECT count(*) FROM content.post_views_raw WHERE day BETWEEN ? AND ?)
            """;

    private final JdbcTemplate jdbc;

    JdbcViewStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<UUID> findPublishedPostId(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        return jdbc
                .queryForList("SELECT id FROM content.posts WHERE slug = ? AND status = 'PUBLISHED'", UUID.class, slug)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<byte[]> saltOf(LocalDate day, byte[] candidate) {
        var sqlDay = Date.valueOf(day);
        jdbc.update(
                "INSERT INTO content.view_salts (day, salt) VALUES (?, ?) ON CONFLICT (day) DO NOTHING",
                sqlDay,
                candidate);
        return jdbc
                .query("SELECT salt FROM content.view_salts WHERE day = ?", (rs, row) -> rs.getBytes("salt"), sqlDay)
                .stream()
                .findFirst();
    }

    @Override
    public void recordView(UUID postId, LocalDate day, String visitorHash) {
        jdbc.update(
                "INSERT INTO content.post_views_raw (post_id, day, visitor_hash) VALUES (?, ?, ?)"
                        + " ON CONFLICT (post_id, day, visitor_hash) DO NOTHING",
                postId,
                Date.valueOf(day),
                visitorHash);
    }

    @Override
    public int rollUpBefore(LocalDate today, int batch) {
        var moved = jdbc.queryForObject(ROLL_UP, Long.class, Date.valueOf(today), batch);
        return moved == null ? 0 : moved.intValue();
    }

    @Override
    public int deleteSaltsBefore(LocalDate today) {
        return jdbc.update("DELETE FROM content.view_salts WHERE day < ?", Date.valueOf(today));
    }

    @Override
    public Map<UUID, Long> totalsOf(Collection<UUID> postIds) {
        var totals = new HashMap<UUID, Long>();
        if (postIds == null || postIds.isEmpty()) {
            return totals;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(TOTALS);
                    var ids = connection.createArrayOf("uuid", postIds.toArray());
                    statement.setArray(1, ids);
                    statement.setArray(2, ids);
                    return statement;
                },
                rs -> {
                    totals.put(rs.getObject("post_id", UUID.class), rs.getLong("views"));
                });
        return totals;
    }

    @Override
    public long viewsBetween(LocalDate from, LocalDate to) {
        var first = Date.valueOf(from);
        var last = Date.valueOf(to);
        var total = jdbc.queryForObject(BETWEEN, Long.class, first, last, first, last);
        return total == null ? 0 : total;
    }

    @Override
    public Map<String, Long> countPostsByStatus() {
        var counts = new HashMap<String, Long>();
        jdbc.query("SELECT status, count(*) AS posts FROM content.posts GROUP BY status", rs -> {
            counts.put(rs.getString("status"), rs.getLong("posts"));
        });
        return counts;
    }
}
