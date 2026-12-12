package com.edgefromzero.forum.facade;

import com.edgefromzero.common.search.SnippetSegment;
import java.time.Instant;
import java.util.List;

/**
 * Full-text search over the visible Threads (ADR 0015, CMS-09), for the combined search of {@code app.search}: the title
 * and the first post ({@code threads.search_vector}); Replies are not searched. A hidden, pending or deleted Thread never
 * matches. Hits are ranked by {@code ts_rank_cd}, then the latest activity.
 */
public interface ThreadSearch {

    /**
     * One page of hits.
     *
     * @param page from 0
     * @param size 1 to 100
     */
    ThreadHits search(ThreadSearchRequest request, int page, int size);

    /**
     * A visible Thread that matched; it lives at {@code /forum/t/<number>/<slug>}.
     *
     * @param solved an accepted answer is set
     * @param lastReplyAt the time of the latest Reply, the creation time until the first
     * @param snippet the matching passage of the first post as plain-text segments
     * @param tags the Thread's Tags by name (FRM-02)
     */
    record ThreadHit(
            long number,
            String slug,
            String title,
            String categorySlug,
            String categoryName,
            int replyCount,
            boolean solved,
            Instant lastReplyAt,
            List<SnippetSegment> snippet,
            List<ThreadHitTag> tags) {}

    /** A Tag of a hit (FRM-02); its page is {@code /forum/tag/<slug>}. */
    record ThreadHitTag(String slug, String name) {}

    /** A page of hits and the number of every matching Thread. */
    record ThreadHits(List<ThreadHit> items, long total) {}
}
