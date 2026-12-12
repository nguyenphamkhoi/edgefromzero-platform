package com.edgefromzero.forum.reply.application;

import com.edgefromzero.forum.reply.domain.Reply;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code forum.replies}. */
public interface ReplyStore {

    /** The Thread's highest number plus one (deleted and hidden Replies count); call it under the Thread's row lock. */
    int nextNumber(UUID threadId);

    void insert(Reply reply, String actor);

    /**
     * Writes the body and the "edited" marker only when the stored version is {@code expectedVersion} and the Reply is not
     * deleted, and raises the version by one; false otherwise.
     */
    boolean update(Reply reply, long expectedVersion, String actor);

    /** Marks the Reply deleted and clears its body; false when it already was. */
    boolean markDeleted(Reply reply, String actor);

    /** A Reply of the Thread by its number, deleted and hidden ones included. */
    Optional<Reply> findByNumber(UUID threadId, int number);

    /** FRM-08: a Reply by its id, deleted and hidden ones included. */
    Optional<Reply> findById(UUID id);

    /** FRM-08: writes the status (a hide or restore); the version and the "edited" marker do not move. */
    void updateStatus(Reply reply, String actor);

    /**
     * FRM-08: one page of the Thread's {@code VISIBLE} and {@code HIDDEN} Replies by number, deleted ones included as
     * placeholders, for a holder of {@code FORUM_MODERATE}.
     */
    List<Reply> listWithHidden(UUID threadId, int page, int size);

    long countWithHidden(UUID threadId);

    /** Replies neither deleted nor hidden (nor pending): the Thread's reply count. */
    int countShown(UUID threadId);

    /** One page of the Thread's {@code VISIBLE} Replies by number, deleted ones included as placeholders. */
    List<Reply> listVisible(UUID threadId, int page, int size);

    long countVisible(UUID threadId);

    /**
     * FRM-14: one page of the Replies {@code viewerId} sees, by number: the {@code VISIBLE} ones (and the {@code HIDDEN}
     * ones for a {@code moderator}) plus the viewer's own that wait for approval; deleted ones as placeholders.
     */
    List<Reply> listShownTo(UUID threadId, boolean moderator, UUID viewerId, int page, int size);

    long countShownTo(UUID threadId, boolean moderator, UUID viewerId);

    /** Every Reply the member wrote that is not deleted, oldest first, for their data export. */
    List<ExportedReply> authoredBy(UUID authorId);

    /** A Reply in the member's data export. */
    record ExportedReply(long threadNumber, int replyNumber, String bodyText, Instant createdAt) {}
}
