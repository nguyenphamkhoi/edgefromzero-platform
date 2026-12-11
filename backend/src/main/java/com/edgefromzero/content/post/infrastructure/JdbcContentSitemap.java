package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.common.sitemap.SitemapEntry;
import com.edgefromzero.common.sitemap.SitemapPage;
import com.edgefromzero.content.facade.ContentSitemap;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * {@link ContentSitemap} over {@code content.posts}, {@code series}, {@code series_lessons}, {@code topics},
 * {@code post_topics} and {@code site_pages} (CMS-11); every Post read filters {@code status = 'PUBLISHED'}. Pages are
 * read by keyset on the unique slug.
 */
@Component
class JdbcContentSitemap implements ContentSitemap {

    private static final String CHANGED = "COALESCE(p.updated_content_at, p.published_at)";

    private static final String POSTS = "SELECT p.slug, " + CHANGED + " AS last_modified FROM content.posts p"
            + " WHERE p.status = 'PUBLISHED' AND p.slug > ? ORDER BY p.slug LIMIT ?";

    private static final String SERIES =
            "SELECT s.slug, COALESCE((SELECT max(" + CHANGED + ") FROM content.series_lessons"
                    + " l JOIN content.posts p ON p.id = l.post_id WHERE l.series_id = s.id AND p.status = 'PUBLISHED'),"
                    + " s.created_at) AS last_modified FROM content.series s WHERE s.slug > ? ORDER BY s.slug LIMIT ?";

    private static final String TOPICS = "SELECT t.slug, max(" + CHANGED + ") AS last_modified FROM content.topics t"
            + " JOIN content.post_topics pt ON pt.topic_id = t.id JOIN content.posts p ON p.id = pt.post_id"
            + " WHERE p.status = 'PUBLISHED' AND t.slug > ? GROUP BY t.slug ORDER BY t.slug LIMIT ?";

    private final JdbcTemplate jdbc;

    JdbcContentSitemap(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Instant> newestPostChange() {
        return newest("SELECT max(" + CHANGED + ") FROM content.posts p WHERE p.status = 'PUBLISHED'");
    }

    @Override
    public Optional<Instant> newestGotchaChange() {
        return newest("SELECT max(" + CHANGED + ") FROM content.posts p WHERE p.status = 'PUBLISHED'"
                + " AND p.kind = 'gotcha'");
    }

    @Override
    public List<SitemapEntry> sitePages() {
        return jdbc.query(
                "SELECT slug, updated_at FROM content.site_pages ORDER BY CASE slug WHEN 'about' THEN 0"
                        + " WHEN 'privacy' THEN 1 ELSE 2 END",
                (rs, row) -> new SitemapEntry(
                        "/" + rs.getString("slug") + "/",
                        rs.getTimestamp("updated_at").toInstant()));
    }

    @Override
    public SitemapPage posts(@Nullable String after, int limit) {
        return page(POSTS, "/posts/", after, limit);
    }

    @Override
    public SitemapPage series(@Nullable String after, int limit) {
        return page(SERIES, "/series/", after, limit);
    }

    @Override
    public SitemapPage topics(@Nullable String after, int limit) {
        return page(TOPICS, "/topics/", after, limit);
    }

    /** Slugs are never empty, so {@code ''} starts before the first. */
    private SitemapPage page(String sql, String prefix, @Nullable String after, int limit) {
        SitemapPage.checkLimit(limit);
        var slugs = new ArrayList<String>();
        var entries = jdbc.query(
                sql,
                (rs, row) -> {
                    var slug = rs.getString("slug");
                    slugs.add(slug);
                    return new SitemapEntry(prefix + slug + "/", instant(rs));
                },
                after == null ? "" : after,
                limit);
        return SitemapPage.of(entries, limit, slugs.isEmpty() ? null : slugs.get(slugs.size() - 1));
    }

    private Optional<Instant> newest(String sql) {
        return Optional.ofNullable(jdbc.queryForObject(sql, Timestamp.class)).map(Timestamp::toInstant);
    }

    private static Instant instant(ResultSet rs) throws SQLException {
        return rs.getTimestamp("last_modified").toInstant();
    }
}
