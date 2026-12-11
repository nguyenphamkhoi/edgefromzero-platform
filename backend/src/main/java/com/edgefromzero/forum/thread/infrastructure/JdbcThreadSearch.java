package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.search.Snippets;
import com.edgefromzero.forum.facade.ThreadSearch;
import com.edgefromzero.forum.facade.ThreadSearchRequest;
import com.edgefromzero.forum.tag.application.ThreadTag;
import com.edgefromzero.forum.tag.application.ThreadTags;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link ThreadSearch} over {@code forum.threads} (CMS-09): {@code search_vector @@ websearch_to_tsquery('english', q)}
 * on visible, not deleted Threads only; the snippet is computed for the page's rows only, and the Tags of the page
 * (FRM-02) come from one more query. FRM-11 adds the filters as bound parameters after the visibility condition: the
 * Category by slug, the Tag by slug, and {@code solved=ONLY} ({@code accepted_reply_id IS NOT NULL}) or {@code FIRST}
 * (Solved Threads ordered before the rest).
 */
@Component
class JdbcThreadSearch implements ThreadSearch {

    private static final int MAX_SIZE = 100;

    private static final String CATEGORY_FILTER =
            " AND t.category_id = (SELECT c.id FROM forum.categories c WHERE c.slug = ?)";

    private static final String TAG_FILTER = " AND EXISTS (SELECT 1 FROM forum.thread_tags tt"
            + " JOIN forum.tags g ON g.id = tt.tag_id WHERE tt.thread_id = t.id AND g.slug = ?)";

    private static final String SOLVED_FILTER = " AND t.accepted_reply_id IS NOT NULL";

    private static final String SOLVED_FIRST = "(accepted_reply_id IS NOT NULL) DESC, ";

    /** By the output columns of both selects of the page query ({@code rank} is an alias, so no table prefix). */
    private static final String RANK_ORDER = "rank DESC, last_reply_at DESC, id";

    private final JdbcTemplate jdbc;
    private final ThreadTags tags;

    JdbcThreadSearch(JdbcTemplate jdbc, ThreadTags tags) {
        this.jdbc = jdbc;
        this.tags = tags;
    }

    /** A row of the page before its Tags are added. */
    private record Row(UUID id, ThreadHit hit) {}

    @Override
    public ThreadHits search(ThreadSearchRequest request, int page, int size) {
        if (request == null
                || request.q() == null
                || request.q().isBlank()
                || request.solved() == null
                || page < 0
                || size < 1
                || size > MAX_SIZE) {
            throw new BusinessException(CommonErrorCode.VALIDATION_FAILED, "The search request is not valid.");
        }
        var filters = new StringBuilder();
        var filterArgs = new ArrayList<Object>();
        if (request.categorySlug() != null) {
            filters.append(CATEGORY_FILTER);
            filterArgs.add(request.categorySlug());
        }
        if (request.tagSlug() != null) {
            filters.append(TAG_FILTER);
            filterArgs.add(request.tagSlug());
        }
        if (request.solved() == ThreadSearchRequest.Solved.ONLY) {
            filters.append(SOLVED_FILTER);
        }
        var order = (request.solved() == ThreadSearchRequest.Solved.FIRST ? SOLVED_FIRST : "") + RANK_ORDER;

        var pageArgs = new ArrayList<Object>();
        pageArgs.add(request.q());
        pageArgs.addAll(filterArgs);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        pageArgs.add(Snippets.MARKERS);
        pageArgs.add(Snippets.HEADLINE_OPTIONS);
        var rows = jdbc.query(
                pageSql(filters.toString(), order),
                (rs, row) -> new Row(rs.getObject("id", UUID.class), hit(rs)),
                pageArgs.toArray());
        var pageTags = tags.of(rows.stream().map(Row::id).toList());
        var items = rows.stream()
                .map(row -> withTags(row.hit(), pageTags.getOrDefault(row.id(), List.of())))
                .toList();

        var countArgs = new ArrayList<Object>();
        countArgs.add(request.q());
        countArgs.addAll(filterArgs);
        var total = jdbc.queryForObject(
                "SELECT count(*) FROM forum.threads t WHERE " + JdbcThreadStore.VISIBLE
                        + " AND t.search_vector @@ websearch_to_tsquery('english', ?)" + filters,
                Long.class,
                countArgs.toArray());
        return new ThreadHits(items, total == null ? 0 : total);
    }

    /** The page query: {@code filters} and {@code order} are fixed SQL fragments of this class, never input. */
    private static String pageSql(String filters, String order) {
        return "WITH q AS (SELECT websearch_to_tsquery('english', ?) AS query),"
                + " hits AS (SELECT t.id, t.number, t.slug, t.title, t.category_id, t.reply_count, t.accepted_reply_id,"
                + " t.last_reply_at, t.first_body_text, ts_rank_cd(t.search_vector, q.query) AS rank"
                + " FROM forum.threads t CROSS JOIN q WHERE " + JdbcThreadStore.VISIBLE
                + " AND t.search_vector @@ q.query"
                + filters
                + " ORDER BY " + order
                + " LIMIT ? OFFSET ?)"
                + " SELECT h.id, h.number, h.slug, h.title, c.slug AS category_slug, c.name AS category_name,"
                + " h.reply_count, h.accepted_reply_id IS NOT NULL AS solved, h.last_reply_at,"
                + " ts_headline('english', translate(h.first_body_text, ?, ''), q.query, ?) AS headline"
                + " FROM hits h JOIN forum.categories c ON c.id = h.category_id CROSS JOIN q"
                + " ORDER BY " + order;
    }

    private static ThreadHit hit(ResultSet rs) throws SQLException {
        return new ThreadHit(
                rs.getLong("number"),
                rs.getString("slug"),
                rs.getString("title"),
                rs.getString("category_slug"),
                rs.getString("category_name"),
                rs.getInt("reply_count"),
                rs.getBoolean("solved"),
                rs.getTimestamp("last_reply_at").toInstant(),
                Snippets.split(rs.getString("headline")),
                List.of());
    }

    private static ThreadHit withTags(ThreadHit hit, List<ThreadTag> threadTags) {
        return new ThreadHit(
                hit.number(),
                hit.slug(),
                hit.title(),
                hit.categorySlug(),
                hit.categoryName(),
                hit.replyCount(),
                hit.solved(),
                hit.lastReplyAt(),
                hit.snippet(),
                threadTags.stream()
                        .map(tag -> new ThreadHitTag(tag.slug(), tag.name()))
                        .toList());
    }
}
