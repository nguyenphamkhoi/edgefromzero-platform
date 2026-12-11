package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.RevisionReason;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The {@link PostRevisionHook} of CMS-03: writes a Revision in the transaction of the change ({@code MANDATORY}, so a
 * failed insert rolls the change back). A plain edit of a Draft or Unpublished Post never reaches it.
 */
@Component
class StoredPostRevisionHook implements PostRevisionHook {

    private final PostRevisionStore revisions;

    StoredPostRevisionHook(PostRevisionStore revisions) {
        this.revisions = revisions;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSubmitted(Post post, UUID actorId) {
        revisions.append(post, RevisionReason.SUBMIT, actorId.toString(), post.updatedAt());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onPublishedEdit(Post post, UUID actorId) {
        revisions.append(post, RevisionReason.EDIT_PUBLISHED, actorId.toString(), post.updatedAt());
    }

    /**
     * A Post submitted before CMS-03 has no {@code SUBMIT} Revision; its comment stays only in the audit entry, and the
     * send back is not refused for it.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSentBack(Post post, UUID actorId, String comment) {
        revisions.commentNewestSubmit(post.id(), comment, actorId.toString(), post.updatedAt());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void onRestored(Post post, UUID actorId) {
        revisions.append(post, RevisionReason.RESTORE, actorId.toString(), post.updatedAt());
    }
}
