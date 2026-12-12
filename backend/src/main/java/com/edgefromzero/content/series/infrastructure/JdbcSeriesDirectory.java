package com.edgefromzero.content.series.infrastructure;

import com.edgefromzero.content.facade.SeriesDirectory;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link SeriesDirectory} over {@code content.series}, {@code series_lessons} and {@code posts}: the inner joins keep
 * only Lessons whose Post is {@code PUBLISHED}, so a Series without one gives no row.
 */
@Component
class JdbcSeriesDirectory implements SeriesDirectory {

    private static final String PUBLISHED = "SELECT s.slug, s.title, s.description, count(*) AS lessons"
            + " FROM content.series s JOIN content.series_lessons l ON l.series_id = s.id"
            + " JOIN content.posts p ON p.id = l.post_id AND p.status = 'PUBLISHED'"
            + " WHERE s.slug = ? GROUP BY s.id, s.slug, s.title, s.description";

    private final JdbcTemplate jdbc;

    JdbcSeriesDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PublishedSeries> findPublished(String slug) {
        if (slug == null) {
            return Optional.empty();
        }
        return jdbc
                .query(
                        PUBLISHED,
                        (rs, row) -> new PublishedSeries(
                                rs.getString("slug"),
                                rs.getString("title"),
                                rs.getString("description"),
                                rs.getInt("lessons")),
                        slug)
                .stream()
                .findFirst();
    }
}
