package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.ReportNotifications;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.report-outcome} (FRM-12, ARCHITECTURE 6.4): on {@code forum.report.decided} each reporter gets
 * {@code REPORT_OUTCOME}, and with a Ban request the Administrators get {@code MODERATION_QUEUE}. Transactional with its
 * inbox row, so a duplicate delivery has no extra effect.
 */
@Component
public class ReportOutcomeSubscriber {

    public static final String NAME = "notification.report-outcome";

    /** The consumer's own view of {@code forum.report.decided} v1 (no import from forum's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReportDecided(
            String targetType,
            UUID targetId,
            String decision,
            boolean banRequested,
            List<UUID> reporterIds,
            UUID decidedBy) {}

    private final ReportNotifications notifications;
    private final ObjectMapper objectMapper;

    ReportOutcomeSubscriber(ReportNotifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "forum.report.decided", schema = "notification")
    public void onReportDecided(EventEnvelope event) {
        ReportDecided payload;
        try {
            payload = objectMapper.treeToValue(event.payload(), ReportDecided.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId(), e);
        }
        if (payload == null
                || payload.targetType() == null
                || payload.targetId() == null
                || payload.decision() == null) {
            throw new IllegalArgumentException("Event " + event.eventId() + " names no target or decision");
        }
        notifications.reportDecided(
                event.eventId(),
                payload.targetType(),
                payload.targetId(),
                payload.decision(),
                payload.banRequested(),
                payload.reporterIds());
    }
}
