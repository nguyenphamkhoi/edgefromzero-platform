package com.edgefromzero.forum.antispam.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The anti-spam reads and writes of {@code forum.threads} and {@code forum.replies} (FRM-14): the daily counts of a
 * Member's own posts, the state of a post a Moderator approves or rejects, the conditional approval and rejection, and
 * the hiding of a banned Member's pending posts.
 */
public interface PostingStore {

    /** How many posts of {@code kind} the author wrote at or after {@code since}, deleted ones included, and the oldest. */
    Counted postedSince(UUID authorId, PostKind kind, Instant since);

    /** The post, whatever its status, deleted ones included; empty for an unknown id. */
    Optional<PostState> find(PostKind kind, UUID id);

    /**
     * {@code PENDING_APPROVAL} → {@code VISIBLE} with one {@code UPDATE … WHERE status = 'PENDING_APPROVAL'} on a post
     * that is not deleted; a Thread's last activity becomes {@code at}. False when it no longer waited.
     */
    boolean approve(PostKind kind, UUID id, Instant at, String actor);

    /**
     * Soft-deletes a post that waits for approval (a Reply's body is cleared) with one conditional {@code UPDATE}; false
     * when it no longer waited.
     */
    boolean reject(PostKind kind, UUID id, Instant at, String actor);

    /** Every pending, not deleted Thread and Reply of the author becomes {@code HIDDEN}; how many rows changed. */
    int hidePendingOf(UUID authorId, Instant at);

    /** A count in a time window and its oldest row (null when there is none). */
    record Counted(long count, @Nullable Instant oldest) {}

    /**
     * A post as the approval sees it: its Thread ({@code threadId} is the post itself for a Thread), the author (null for
     * a system Thread), the status name, whether it is deleted, and the Reply's number (null for a Thread).
     */
    record PostState(
            UUID id,
            UUID threadId,
            @Nullable UUID authorId,
            String status,
            boolean deleted,
            @Nullable Integer replyNumber) {

        public boolean pending() {
            return !deleted && "PENDING_APPROVAL".equals(status);
        }
    }
}
