package com.edgefromzero.forum.antispam.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.forum.antispam.application.HidePendingPosts;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code forum.ban-pending-posts} (FRM-14, Phase 2 decision 34, ARCHITECTURE 6.4): on {@code identity.user.banned} the
 * member's Threads and Replies that wait for approval become hidden and leave the Moderation queue. Transactional with
 * its inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class BanPendingPostsSubscriber {

    public static final String NAME = "forum.ban-pending-posts";

    private final HidePendingPosts hide;

    BanPendingPostsSubscriber(HidePendingPosts hide) {
        this.hide = hide;
    }

    @EventSubscriber(name = NAME, patterns = "identity.user.banned", schema = "forum")
    public void onBanned(EventEnvelope event) {
        var userId = event.payload().path("userId").asText(null);
        if (userId == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no userId");
        }
        hide.hidePendingOf(UUID.fromString(userId));
    }
}
