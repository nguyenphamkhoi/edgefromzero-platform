package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;
import java.util.UUID;

/**
 * What the Publishing workflow and the edit hand to Revisions (CMS-02, CMS-03, Phase 2 decision 45). Each method is
 * called in the transaction of the change, after the Post is stored, with the account that made it, so a hook that
 * throws rolls the change back. The Revision's time is the Post's {@code updated_at} of the change.
 */
public interface PostRevisionHook {

    /** A Post was submitted for review: a {@code SUBMIT} Revision. */
    void onSubmitted(Post post, UUID actorId);

    /** A Published Post was edited (live at once): an {@code EDIT_PUBLISHED} Revision. */
    void onPublishedEdit(Post post, UUID actorId);

    /** A Post was sent back to Draft: the Review comment goes onto its newest {@code SUBMIT} Revision. */
    void onSentBack(Post post, UUID actorId, String comment);

    /** A Revision was restored into the Post as a new change: a {@code RESTORE} Revision. */
    void onRestored(Post post, UUID actorId);
}
