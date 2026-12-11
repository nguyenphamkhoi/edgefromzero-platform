package com.edgefromzero.forum.reaction.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * One Reaction: a Member's sign of one kind on one post, at most one per member, post and kind (the key is all four
 * fields). A post's author cannot react to it; a system Thread (no author) takes Reactions from everyone.
 */
public record Reaction(ReactionTarget targetType, UUID targetId, UUID userId, ReactionKind kind) {

    public Reaction {
        Objects.requireNonNull(targetType);
        Objects.requireNonNull(targetId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(kind);
    }

    /**
     * The Reaction of {@code memberId} on a post written by {@code authorId} (null for a system Thread).
     *
     * @throws OwnPostReactionException when the member wrote the post
     */
    public static Reaction on(
            ReactionTarget targetType, UUID targetId, UUID authorId, UUID memberId, ReactionKind kind) {
        if (memberId.equals(authorId)) {
            throw new OwnPostReactionException();
        }
        return new Reaction(targetType, targetId, memberId, kind);
    }
}
