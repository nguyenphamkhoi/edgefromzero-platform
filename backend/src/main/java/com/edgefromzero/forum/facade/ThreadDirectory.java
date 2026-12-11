package com.edgefromzero.forum.facade;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Visible Threads for other modules (ARCHITECTURE 6.1; notifications, Open Graph, search). A hidden, pending or deleted
 * Thread is unknown here. CMS-08 added {@code discussionOf(postId)}.
 */
public interface ThreadDirectory {

    /** The longest {@code excerpt}: the start of the first post's plain text. */
    int EXCERPT_MAX = 200;

    Optional<ThreadSummary> byNumber(long number);

    Optional<ThreadSummary> byId(UUID id);

    /** How many of the newest Replies {@link #discussionOf} returns (CMS-08). */
    int DISCUSSION_REPLIES = 3;

    /**
     * CMS-08: the Discussion thread of blog post {@code postId}, while it is visible; empty when it is not created yet,
     * hidden or pending. One query for the thread and one for its Replies.
     */
    Optional<Discussion> discussionOf(UUID postId);

    /**
     * A blog post's Discussion thread.
     *
     * @param replyCount the Replies neither deleted nor hidden
     * @param latestReplies the {@link #DISCUSSION_REPLIES} newest visible, not deleted Replies, oldest of them first
     */
    record Discussion(
            UUID id, long number, String slug, int replyCount, boolean locked, List<DiscussionReply> latestReplies) {

        public Discussion {
            latestReplies = List.copyOf(latestReplies);
        }
    }

    /**
     * A Reply of a Discussion thread.
     *
     * @param authorId the Reply's author; the caller reads them through {@code MemberDirectory} (a deleted account is
     *     absent there)
     * @param excerpt the Reply's plain text, cut to {@link #EXCERPT_MAX} characters
     */
    record DiscussionReply(int number, UUID authorId, String excerpt, Instant createdAt) {}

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
