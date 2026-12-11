package com.edgefromzero.forum.facade;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Visible Threads for other modules (ARCHITECTURE 6.1; notifications, Open Graph, search). A hidden, pending or deleted
 * Thread is unknown here. CMS-08 adds {@code discussionOf(postId)}.
 */
public interface ThreadDirectory {

    /** The longest {@code excerpt}: the start of the first post's plain text. */
    int EXCERPT_MAX = 200;

    Optional<ThreadSummary> byNumber(long number);

    Optional<ThreadSummary> byId(UUID id);

    /**
     * A visible Thread.
     *
     * @param excerpt the first post's plain text, cut to {@link #EXCERPT_MAX} characters
     * @param categorySlug the Slug of its Category
     */
    record ThreadSummary(
            UUID id,
            long number,
            String slug,
            String title,
            String excerpt,
            String categorySlug,
            Instant createdAt,
            int replyCount) {}
}
