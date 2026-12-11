package com.edgefromzero.forum.thread.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.forum.thread.application.ForumMemberErasure;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code forum.account-deletion} (Phase 2 decision 33, ARCHITECTURE 6.4): on {@code identity.user.deleted} the forum
 * keeps the account's Threads (shown without author) and deletes the personal rows later features add. Transactional
 * with its inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class ForumAccountDeletion {

    public static final String NAME = "forum.account-deletion";

    private final ForumMemberErasure erasure;

    ForumAccountDeletion(ForumMemberErasure erasure) {
        this.erasure = erasure;
    }

    @EventSubscriber(name = NAME, patterns = "identity.user.deleted", schema = "forum")
    public void onDeleted(EventEnvelope event) {
        var userId = event.payload().path("userId").asText(null);
        if (userId == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no userId");
        }
        erasure.eraseMember(UUID.fromString(userId));
    }
}
