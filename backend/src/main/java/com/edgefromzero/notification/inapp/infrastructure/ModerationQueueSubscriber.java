package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.ReportNotifications;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.moderation-queue} (FRM-12, ARCHITECTURE 6.4): on {@code forum.report.created} the Moderators and
 * Administrators get {@code MODERATION_QUEUE}. Transactional with its inbox row, so a duplicate delivery has no extra
 * effect.
 */
@Component
public class ModerationQueueSubscriber {

    public static final String NAME = "notification.moderation-queue";

    /** The consumer's own view of {@code forum.report.created} v1 (no import from forum's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReportCreated(UUID reportId, String targetType, UUID targetId, boolean hidden) {}

    private final ReportNotifications notifications;
    private final ObjectMapper objectMapper;

    ModerationQueueSubscriber(ReportNotifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "forum.report.created", schema = "notification")
    public void onReportCreated(EventEnvelope event) {
        ReportCreated payload;
        try {
            payload = objectMapper.treeToValue(event.payload(), ReportCreated.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId(), e);
        }
        if (payload == null || payload.targetType() == null || payload.targetId() == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " names no target");
        }
        notifications.reportCreated(event.eventId(), payload.targetType(), payload.targetId(), payload.hidden());
    }
}
