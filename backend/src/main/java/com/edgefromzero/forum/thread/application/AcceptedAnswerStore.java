package com.edgefromzero.forum.thread.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * The Replies an Accepted answer points at (FRM-07), read from {@code forum.replies}: the Reply a Member wants to accept
 * and the one shown under the first post. The Thread's {@code accepted_reply_id} itself is written through
 * {@link ThreadStore#updateReplies}.
 */
public interface AcceptedAnswerStore {

    /** A Reply of the Thread by its number, deleted, hidden and pending ones included. */
    Optional<AnswerReply> findByNumber(UUID threadId, int number);

    /** A Reply by its id, deleted, hidden and pending ones included. */
    Optional<AnswerReply> findById(UUID replyId);

    /**
     * A Reply as an Accepted answer needs it; {@code shown} is true while it is {@code VISIBLE} and not deleted, the only
     * Replies that may be accepted or shown as the answer. {@code bodyHtml} is null once deleted.
     */
    record AnswerReply(
            UUID id,
            UUID threadId,
            int number,
            UUID authorId,
            @Nullable String bodyHtml,
            Instant createdAt,
            boolean shown) {}
}
