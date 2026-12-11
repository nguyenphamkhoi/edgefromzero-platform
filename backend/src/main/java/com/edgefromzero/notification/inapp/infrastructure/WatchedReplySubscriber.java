package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.WatchedReplyNotifications;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.watched-reply} (FRM-10, ARCHITECTURE 6.4): on {@code forum.reply.created} the watchers the forum
 * named get {@code REPLY_IN_WATCHED}. Transactional with its inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class WatchedReplySubscriber {

    public static final String NAME = "notification.watched-reply";

    /** The consumer's own view of {@code forum.reply.created} v1 (no import from forum's application). */
    record ReplyCreated(UUID threadId, UUID replyId, int number, UUID authorId, List<UUID> recipientIds) {}

    private final WatchedReplyNotifications notifications;
    private final ObjectMapper objectMapper;

    WatchedReplySubscriber(WatchedReplyNotifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "forum.reply.created", schema = "notification")
    public void onReplyCreated(EventEnvelope event) {
        ReplyCreated payload;
        try {
            payload = objectMapper.treeToValue(event.payload(), ReplyCreated.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId(), e);
        }
        if (payload.threadId() == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no threadId");
        }
        notifications.replyCreated(
                event.eventId(), payload.threadId(), payload.number(), payload.authorId(), payload.recipientIds());
    }
}
