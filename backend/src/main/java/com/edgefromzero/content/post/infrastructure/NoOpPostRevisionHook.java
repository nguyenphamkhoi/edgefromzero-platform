package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.content.post.application.PostRevisionHook;
import com.edgefromzero.content.post.domain.Post;
import org.springframework.stereotype.Component;

/** The default {@link PostRevisionHook} until CMS-03 stores revisions: it does nothing. CMS-03 replaces this bean. */
@Component
class NoOpPostRevisionHook implements PostRevisionHook {

    @Override
    public void onSubmitted(Post post) {
        // CMS-03 stores the SUBMITTED revision.
    }

    @Override
    public void onPublishedEdit(Post post) {
        // CMS-03 stores the EDIT_PUBLISHED revision.
    }

    @Override
    public void onSentBack(Post post, String comment) {
        // CMS-03 stores the Review comment; until then it is only in the audit entry.
    }
}
