package com.edgefromzero.content.post.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.content.post.application.PostAuthorErasure;
import com.edgefromzero.content.progress.application.ReadingProgressErasure;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code content.account-deletion} (Phase 2 decision 33, ARCHITECTURE 6.4): on {@code identity.user.deleted} the Posts of
 * the account keep their content and lose their Author ({@code author_id} NULL, shown as the site), and the account's
 * Reading progress is deleted (CMS-14). Transactional with its inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class PostAccountDeletion {

    public static final String NAME = "content.account-deletion";

    private final PostAuthorErasure erasure;
    private final ReadingProgressErasure readingProgress;

    PostAccountDeletion(PostAuthorErasure erasure, ReadingProgressErasure readingProgress) {
        this.erasure = erasure;
        this.readingProgress = readingProgress;
    }

    @EventSubscriber(name = NAME, patterns = "identity.user.deleted", schema = "content")
    public void onDeleted(EventEnvelope event) {
        var userId = event.payload().path("userId").asText(null);
        if (userId == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no userId");
        }
        var member = UUID.fromString(userId);
        erasure.eraseAuthor(member);
        readingProgress.eraseMember(member);
    }
}
