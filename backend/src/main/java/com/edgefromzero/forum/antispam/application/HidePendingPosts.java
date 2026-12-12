package com.edgefromzero.forum.antispam.application;

import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-14 (Phase 2 decision 34): a banned Member's Threads and Replies that wait for approval become {@code HIDDEN}, so
 * they leave the Moderation queue. Run by {@code forum.ban-pending-posts} in the transaction of its inbox row; a second
 * run finds nothing left to hide.
 */
@Service
public class HidePendingPosts {

    private final PostingStore posts;
    private final Clock clock;

    public HidePendingPosts(PostingStore posts, Clock clock) {
        this.posts = posts;
        this.clock = clock;
    }

    /** How many posts were hidden. */
    @Transactional
    public int hidePendingOf(UUID authorId) {
        return posts.hidePendingOf(authorId, clock.instant());
    }
}
