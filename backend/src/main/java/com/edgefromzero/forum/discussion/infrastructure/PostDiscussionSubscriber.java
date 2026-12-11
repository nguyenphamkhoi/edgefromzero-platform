package com.edgefromzero.forum.discussion.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.forum.discussion.application.PostDiscussions;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code forum.post-discussion} (CMS-08, ARCHITECTURE 6.4): the content module's post events drive the post's Discussion
 * thread. Transactional with its inbox row, so a second delivery of one event has no effect; the payload's ids and
 * slugs are all it reads (v1 of each event).
 */
@Component
public class PostDiscussionSubscriber {

    public static final String NAME = "forum.post-discussion";
    static final String PUBLISHED = "content.post.published";
    static final String UNPUBLISHED = "content.post.unpublished";
    static final String SLUG_CHANGED = "content.post.slug-changed";

    private final PostDiscussions discussions;

    PostDiscussionSubscriber(PostDiscussions discussions) {
        this.discussions = discussions;
    }

    @EventSubscriber(
            name = NAME,
            patterns = {PUBLISHED, UNPUBLISHED, SLUG_CHANGED},
            schema = "forum")
    public void onPostEvent(EventEnvelope event) {
        var postId = UUID.fromString(required(event, "postId"));
        switch (event.type()) {
            case PUBLISHED -> discussions.postPublished(postId);
            case UNPUBLISHED -> discussions.postUnpublished(postId);
            case SLUG_CHANGED -> discussions.postSlugChanged(postId, required(event, "newSlug"));
            default ->
                throw new IllegalArgumentException(
                        "Event " + event.eventId() + " has the unexpected type " + event.type());
        }
    }

    private static String required(EventEnvelope event, String field) {
        var value = event.payload().path(field).asText(null);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no " + field);
        }
        return value;
    }
}
