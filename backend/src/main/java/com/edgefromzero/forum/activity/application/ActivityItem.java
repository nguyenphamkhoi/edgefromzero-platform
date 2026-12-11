package com.edgefromzero.forum.activity.application;

import com.edgefromzero.forum.reaction.domain.ReactionTarget;
import java.time.Instant;
import org.springframework.lang.Nullable;

/**
 * One post of a Member's activity list: a Thread's first post ({@code THREAD}, no {@code replyNumber}) or a Reply
 * ({@code REPLY}), with its Thread's number, Slug and title for the link, at most 200 characters of its text and its
 * number of Reactions.
 */
public record ActivityItem(
        ReactionTarget kind,
        long threadNumber,
        String threadSlug,
        String threadTitle,
        @Nullable Integer replyNumber,
        String excerpt,
        Instant createdAt,
        long reactionCount) {

    /** The most characters of a post's text in {@link #excerpt}. */
    public static final int EXCERPT_LENGTH = 200;
}
