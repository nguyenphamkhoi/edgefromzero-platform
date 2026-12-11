package com.edgefromzero.forum.thread.application;

import com.edgefromzero.forum.thread.domain.Pinned;
import java.time.Instant;
import org.springframework.lang.Nullable;

/** A Thread in a list; {@code lastReplyAt} equals {@code createdAt} until the first Reply. */
public record ThreadListItem(
        long number,
        String slug,
        String title,
        ThreadCategory category,
        @Nullable ThreadAuthor author,
        Instant createdAt,
        Instant lastReplyAt,
        int replyCount,
        long viewCount,
        Pinned pinned,
        boolean locked,
        boolean solved) {}
