package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.search.Snippets;
import com.edgefromzero.content.facade.PostSearch;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link PostSearch} over {@code content.posts} (CMS-09): {@code search_vector @@ websearch_to_tsquery('english', q)}
 * or, for a Gotcha, its Error text containing {@code q} ({@code ILIKE}, the pattern escaped). Every query filters
 * {@code status = 'PUBLISHED'}; the snippet is computed for the page's rows only.
 */
@Component
class JdbcPostSearch implements PostSearch {

    private static final int MAX_SIZE = 100;

    private static final String MATCH =
            "p.status = 'PUBLISHED' AND (p.search_vector @@ websearch_to_tsquery('english', ?)"
                    + " OR p.error_text ILIKE ? ESCAPE '\\')";

    private static final String PAGE = "WITH q AS (SELECT websearch_to_tsquery('english', ?) AS query),"
            + " hits AS (SELECT p.id, p.slug, p.title, p.kind, p.error_text, p.excerpt, p.published_at, p.body_text,"
            + " COALESCE(p.error_text ILIKE ? ESCAPE '\\', FALSE) AS error_hit,"
            + " ts_rank_cd(p.search_vector, q.query) AS rank"
            + " FROM content.posts p CROSS JOIN q WHERE p.status = 'PUBLISHED'"
            + " AND (p.search_vector @@ q.query OR p.error_text ILIKE ? ESCAPE '\\')"
            + " ORDER BY error_hit DESC, rank DESC, p.published_at DESC, p.id LIMIT ? OFFSET ?)"
            + " SELECT h.slug, h.title, h.kind, h.error_text, h.excerpt, h.published_at,"
            + " ts_headline('english', translate(h.body_text, ?, ''), q.query, ?) AS headline"
            + " FROM hits h CROSS JOIN q ORDER BY h.error_hit DESC, h.rank DESC, h.published_at DESC, h.id";

    private final JdbcTemplate jdbc;

    JdbcPostSearch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PostHits search(String query, int page, int size) {
        if (query == null || query.isBlank() || page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "The search request is not valid.");
        }
        var pattern = containsPattern(query);
        var items = jdbc.query(
                PAGE,
                (rs, row) -> hit(rs),
                query,
                pattern,
                pattern,
                size,
                (long) page * size,
                Snippets.MARKERS,
                Snippets.HEADLINE_OPTIONS);
        var total =
                jdbc.queryForObject("SELECT count(*) FROM content.posts p WHERE " + MATCH, Long.class, query, pattern);
        return new PostHits(items, total == null ? 0 : total);
    }

    /** {@code %q%} with {@code \}, {@code %} and {@code _} of {@code q} escaped, for {@code ILIKE … ESCAPE '\'}. */
    static String containsPattern(String query) {
        var escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static PostHit hit(ResultSet rs) throws SQLException {
        var kind = rs.getString("kind");
        var errorText = rs.getString("error_text");
        return new PostHit(
                rs.getString("slug"),
                "gotcha".equals(kind) && errorText != null ? errorText : rs.getString("title"),
                kind,
                rs.getString("excerpt"),
                rs.getTimestamp("published_at").toInstant(),
                Snippets.split(rs.getString("headline")));
    }
}
