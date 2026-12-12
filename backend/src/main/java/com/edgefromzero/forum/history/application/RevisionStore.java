package com.edgefromzero.forum.history.application;

import com.edgefromzero.forum.history.domain.Revision;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Persistence of {@code forum.reply_revisions}. */
public interface RevisionStore {

    /**
     * Appends the next revision of a Thread's first post (the post's highest number plus one); call it after the Thread's
     * own conditional update, whose row lock serialises the numbers. Answers the number.
     */
    int appendFirstPost(UUID threadId, String title, String bodyHtml, UUID editedBy, Instant at);

    /** Appends the next revision of a Reply, as {@link #appendFirstPost} does; answers the number. */
    int appendReply(UUID threadId, UUID replyId, String bodyHtml, UUID editedBy, Instant at);

    /** Deletes every revision of the Reply; answers how many. */
    int deleteOfReply(UUID replyId);

    /** One page of the first post's revisions, newest first. */
    List<Revision> pageOfFirstPost(UUID threadId, int page, int size);

    long countOfFirstPost(UUID threadId);

    /** One page of the Reply's revisions, newest first. */
    List<Revision> pageOfReply(UUID replyId, int page, int size);

    long countOfReply(UUID replyId);
}
