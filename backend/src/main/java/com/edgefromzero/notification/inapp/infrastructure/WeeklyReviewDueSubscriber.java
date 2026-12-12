package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.EventSubscriber;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * {@code notification.weekly-review-due} (JRN-11 slice B, ARCHITECTURE 6.4): on {@code journal.weekly-review.due} one
 * {@code WEEKLY_REVIEW_DUE} notification to {@code userId}, "Your weekly review for &lt;isoWeek&gt; is ready"
 * ({@link NotificationTitle#weeklyReviewDue}), with the link {@code /journal/reviews/<isoWeek>}; the event carries no
 * journal content (decision 27). Transactional with its inbox row, and {@code notify} is unique per source event, so a
 * second delivery writes nothing more. {@code WEEKLY_REVIEW_DUE} is in-app only (Phase 2 plan decision 10).
 */
@Component
public class WeeklyReviewDueSubscriber {

    public static final String NAME = "notification.weekly-review-due";

    /** The consumer's own view of {@code journal.weekly-review.due} v1 (no import from journal's application). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record WeeklyReviewDue(UUID reviewId, UUID userId, String isoWeek) {}

    private final Notifications notifications;
    private final ObjectMapper objectMapper;

    WeeklyReviewDueSubscriber(Notifications notifications, ObjectMapper objectMapper) {
        this.notifications = notifications;
        this.objectMapper = objectMapper;
    }

    @EventSubscriber(name = NAME, patterns = "journal.weekly-review.due", schema = "notification")
    public void onWeeklyReviewDue(EventEnvelope event) {
        var due = read(event);
        notifications.notify(
                Set.of(due.userId()),
                NotificationType.WEEKLY_REVIEW_DUE,
                NotificationTitle.weeklyReviewDue(due.isoWeek()),
                "/journal/reviews/" + due.isoWeek(),
                event.eventId());
    }

    private WeeklyReviewDue read(EventEnvelope event) {
        try {
            var due = objectMapper.treeToValue(event.payload(), WeeklyReviewDue.class);
            if (due == null || due.userId() == null || due.isoWeek() == null) {
                throw new IllegalArgumentException("Event " + event.eventId() + " names no member or week");
            }
            return due;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Unreadable payload of event " + event.eventId());
        }
    }
}
