package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.MentionNotifications;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.mention} (FRM-05, ARCHITECTURE 6.4): on {@code forum.member.mentioned} the Members the forum named
 * get {@code MENTION}. Transactional with its inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class MentionSubscriber {

    public static final String NAME = "notification.mention";

    /** The consumer's own view of {@code forum.member.mentioned} v1 (no import from forum's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record MemberMentioned(
            UUID threadId, UUID replyId, Integer replyNumber, UUID authorId, List<UUID> mentionedUserIds) {}

    private final MentionNotifications notifications;
    private final ObjectMapper objectMapper;

    MentionSubscriber(MentionNotifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "forum.member.mentioned", schema = "notification")
    public void onMentioned(EventEnvelope event) {
        MemberMentioned payload;
        try {
            payload = objectMapper.treeToValue(event.payload(), MemberMentioned.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId(), e);
        }
        if (payload == null || payload.threadId() == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " carries no threadId");
        }
        notifications.mentioned(
                event.eventId(),
                payload.threadId(),
                payload.replyNumber(),
                payload.authorId(),
                payload.mentionedUserIds());
    }
}
