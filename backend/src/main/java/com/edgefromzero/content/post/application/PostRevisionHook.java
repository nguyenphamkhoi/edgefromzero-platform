package com.edgefromzero.content.post.application;

import com.edgefromzero.content.post.domain.Post;

/**
 * What the Publishing workflow hands to Revisions (CMS-03, Phase 2 decision 45). Each method is called in the
 * transaction of the change, after the Post is stored, so a hook that throws rolls the change back. Until CMS-03 the
 * default bean does nothing, and the send-back comment lives only in the audit entry.
 */
public interface PostRevisionHook {

    /** A Post was submitted for review. */
    void onSubmitted(Post post);

    /** A Published Post was edited (live at once). */
    void onPublishedEdit(Post post);

    /** A Post was sent back to Draft with the Administrator's Review comment. */
    void onSentBack(Post post, String comment);
}
