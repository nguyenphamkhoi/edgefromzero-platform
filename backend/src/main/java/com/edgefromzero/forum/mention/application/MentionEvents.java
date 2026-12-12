package com.edgefromzero.forum.mention.application;

import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The event of Mentions (ARCHITECTURE 6.4), published through the forum outbox. */
public final class MentionEvents {

    public static final String MENTIONED = "forum.member.mentioned";
    public static final int VERSION = 1;

    private MentionEvents() {}

    /**
     * {@code forum.member.mentioned} v1, at most once per save of a post, in the transaction that saves it.
     * {@code replyId} and {@code replyNumber} are null for a Thread's first post; {@code mentionedUserIds} (1–10) are the
     * Members newly mentioned, never the author and none who set the Thread (or its Category) to Muted.
     */
    public record MemberMentioned(
            UUID threadId,
            @Nullable UUID replyId,
            @Nullable Integer replyNumber,
            UUID authorId,
            List<UUID> mentionedUserIds) {}
}
