package com.edgefromzero.forum.history.application;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-09: keeps the version of a post that a late edit replaced, and forgets a deleted Reply's revisions. Each method runs
 * inside the transaction of the edit or deletion that calls it (FRM-03's {@code editThread}, FRM-04's {@code editReply}
 * and {@code deleteOwnReply}), with the values stored before the change; the callers check every right.
 */
@Service
public class EditHistory {

    private final RevisionStore revisions;

    public EditHistory(RevisionStore revisions) {
        this.revisions = revisions;
    }

    /** Keeps the replaced title and first post of a Thread, edited by {@code editedBy} at {@code at}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int keepFirstPost(UUID threadId, String title, String bodyHtml, UUID editedBy, Instant at) {
        return revisions.appendFirstPost(threadId, title, bodyHtml, editedBy, at);
    }

    /** Keeps the replaced body of a Reply, edited by {@code editedBy} at {@code at}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int keepReply(UUID threadId, UUID replyId, String bodyHtml, UUID editedBy, Instant at) {
        return revisions.appendReply(threadId, replyId, bodyHtml, editedBy, at);
    }

    /** The Reply was deleted: its revisions go with its body. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forgetReply(UUID replyId) {
        revisions.deleteOfReply(replyId);
    }
}
