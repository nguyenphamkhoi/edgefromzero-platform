package com.edgefromzero.content.facade;

import com.edgefromzero.common.search.SnippetSegment;
import java.time.Instant;
import java.util.List;

/**
 * Full-text search over the Published Posts (ADR 0015, CMS-09), for the combined search of {@code app.search}. A Draft,
 * In review, Scheduled or Unpublished Post never matches. Hits are ranked: a Gotcha whose Error text contains the query
 * first, then by {@code ts_rank_cd}, then newest {@code published_at}.
 */
public interface PostSearch {

    /**
     * One page of hits.
     *
     * @param query the visitor's text, trimmed, 2 to 100 characters (checked by the caller)
     * @param page from 0
     * @param size 1 to 100
     */
    PostHits search(String query, int page, int size);

    /**
     * A Published Post that matched.
     *
     * @param displayTitle the Error text of a Gotcha, the title otherwise
     * @param kind {@code article}, {@code show-notes} or {@code gotcha}
     * @param snippet the matching passage of the body as plain-text segments
     */
    record PostHit(
            String slug,
            String displayTitle,
            String kind,
            String excerpt,
            Instant publishedAt,
            List<SnippetSegment> snippet) {}

    /** A page of hits and the number of every matching Post. */
    record PostHits(List<PostHit> items, long total) {}
}
