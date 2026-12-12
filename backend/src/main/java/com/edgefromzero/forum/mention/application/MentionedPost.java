package com.edgefromzero.forum.mention.application;

import com.edgefromzero.forum.mention.domain.MentionTarget;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** The post whose Mentions are recorded: a Thread's first post ({@code replyId} null) or one of its Replies. */
public record MentionedPost(
        UUID threadId,
        UUID categoryId,
        @Nullable UUID replyId,
        @Nullable Integer replyNumber,
        UUID authorId) {

    public MentionedPost {
        Objects.requireNonNull(threadId, "threadId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(authorId, "authorId");
        if ((replyId == null) != (replyNumber == null)) {
            throw new IllegalArgumentException("A Reply needs both its id and its number");
        }
    }

    public static MentionedPost firstPost(UUID threadId, UUID categoryId, UUID authorId) {
        return new MentionedPost(threadId, categoryId, null, null, authorId);
    }

    public static MentionedPost reply(UUID threadId, UUID categoryId, UUID replyId, int replyNumber, UUID authorId) {
        return new MentionedPost(threadId, categoryId, replyId, replyNumber, authorId);
    }

    MentionTarget target() {
        return replyId == null ? MentionTarget.THREAD : MentionTarget.REPLY;
    }

    UUID targetId() {
        return replyId == null ? threadId : replyId;
    }
}
