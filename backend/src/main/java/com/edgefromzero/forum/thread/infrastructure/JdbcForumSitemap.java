package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.forum.facade.ForumSitemap;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * {@link ForumSitemap} over {@code forum.categories} and {@code forum.threads} (CMS-11); every Thread read keeps visible,
 * not deleted Threads only. Categories are paged by keyset on the unique slug, Threads on ({@code last_reply_at},
 * {@code number}) descending, the partial index {@code threads_activity_idx}; a Thread cursor is
 * {@code <ISO instant>/<number>}.
 */
@Component
class JdbcForumSitemap implements ForumSitemap {

    private static final String CATEGORIES = "SELECT c.slug, COALESCE((SELECT max(t.last_reply_at) FROM forum.threads t"
            + " WHERE t.category_id = c.id AND " + JdbcThreadStore.VISIBLE + "), c.updated_at) AS last_modified"
            + " FROM forum.categories c WHERE c.slug > ? ORDER BY c.slug LIMIT ?";

    private static final String THREADS = "SELECT t.number, t.slug, t.last_reply_at FROM forum.threads t WHERE "
            + JdbcThreadStore.VISIBLE + "%s ORDER BY t.last_reply_at DESC, t.number DESC LIMIT ?";

    private final JdbcTemplate jdbc;

    JdbcForumSitemap(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Instant> newestActivity() {
        return Optional.ofNullable(jdbc.queryForObject(
                        "SELECT max(t.last_reply_at) FROM forum.threads t WHERE " + JdbcThreadStore.VISIBLE,
                        Timestamp.class))
                .map(Timestamp::toInstant);
    }

    @Override
    public SitemapPage categories(@Nullable String after, int limit) {
        SitemapPage.checkLimit(limit);
        var slugs = new ArrayList<String>();
        var entries = jdbc.query(
                CATEGORIES,
                (rs, row) -> {
                    var slug = rs.getString("slug");
                    slugs.add(slug);
                    return new SitemapEntry(
                            "/forum/c/" + slug, rs.getTimestamp("last_modified").toInstant());
                },
                after == null ? "" : after,
                limit);
        return SitemapPage.of(entries, limit, slugs.isEmpty() ? null : slugs.getLast());
    }

    @Override
    public SitemapPage threads(@Nullable String after, int limit) {
        SitemapPage.checkLimit(limit);
        var keys = new ArrayList<String>();
        RowMapper<SitemapEntry> mapper = (rs, row) -> {
            var number = rs.getLong("number");
            var activity = rs.getTimestamp("last_reply_at").toInstant();
            keys.add(activity + "/" + number);
            return new SitemapEntry("/forum/t/" + number + "/" + rs.getString("slug"), activity);
        };
        List<SitemapEntry> entries;
        if (after == null) {
            entries = jdbc.query(THREADS.formatted(""), mapper, limit);
        } else {
            var cursor = Cursor.parse(after);
            entries = jdbc.query(
                    THREADS.formatted(" AND (t.last_reply_at, t.number) < (?, ?)"),
                    mapper,
                    Timestamp.from(cursor.activity()),
                    cursor.number(),
                    limit);
        }
        return SitemapPage.of(entries, limit, keys.isEmpty() ? null : keys.getLast());
    }

    /** The last Thread of a page: its activity and number. */
    private record Cursor(Instant activity, long number) {

        static Cursor parse(String value) {
            var slash = value.indexOf('/');
            if (slash < 0) {
                throw new IllegalArgumentException("Not a thread sitemap cursor: " + value);
            }
            try {
                return new Cursor(Instant.parse(value.substring(0, slash)), Long.parseLong(value.substring(slash + 1)));
            } catch (DateTimeParseException | NumberFormatException e) {
                throw new IllegalArgumentException("Not a thread sitemap cursor: " + value, e);
            }
        }
    }
}
