package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.notification.FakeMemberContacts;
import com.edgefromzero.notification.inapp.FakeNotificationStore;
import com.edgefromzero.notification.inapp.application.Notifications;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import com.edgefromzero.notification.preference.FakePreferenceStore;
import com.edgefromzero.notification.preference.application.ChannelDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** JRN-11 slice B: {@code notification.weekly-review-due} with in-memory stores. */
class WeeklyReviewDueSubscriberTest {

    private static final Instant NOW = Instant.parse("2026-12-14T06:00:00Z");

    private final ObjectMapper mapper = new ObjectMapper();
    private final FakeNotificationStore store = new FakeNotificationStore();
    // No address is asked for: WEEKLY_REVIEW_DUE is in-app only (Phase 2 plan decision 10).
    private final Notifications notifications = new Notifications(
            store,
            new ChannelDecision(new FakePreferenceStore()),
            FakeMemberContacts.of(ids -> Map.of()),
            null,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "https://beta.example.test");
    private final WeeklyReviewDueSubscriber subscriber = new WeeklyReviewDueSubscriber(notifications, mapper);

    private final UUID ada = UUID.randomUUID();

    private EventEnvelope event(UUID userId, String isoWeek) {
        var payload = mapper.createObjectNode()
                .put("reviewId", UUID.randomUUID().toString())
                .put("userId", userId == null ? null : userId.toString())
                .put("isoWeek", isoWeek)
                .put("futureField", "ignored");
        return new EventEnvelope(UUID.randomUUID(), "journal.weekly-review.due", 1, NOW, "journal", payload);
    }

    @Test
    void onWeeklyReviewDue_notifiesTheOwnerWithTheFixedTitleAndTheReviewLink() {
        var event = event(ada, "2026-W50");

        subscriber.onWeeklyReviewDue(event);

        assertThat(store.rows).singleElement().satisfies(row -> {
            assertThat(row.userId).isEqualTo(ada);
            assertThat(row.type).isEqualTo(NotificationType.WEEKLY_REVIEW_DUE);
            assertThat(row.title).isEqualTo("Your weekly review for 2026-W50 is ready");
            assertThat(row.link).isEqualTo("/journal/reviews/2026-W50");
            assertThat(row.sourceEventId).isEqualTo(event.eventId());
        });
    }

    @Test
    void onWeeklyReviewDue_sameEventTwice_writesOneNotification() {
        var event = event(ada, "2026-W53");

        subscriber.onWeeklyReviewDue(event);
        subscriber.onWeeklyReviewDue(event);

        assertThat(store.rows).hasSize(1);
    }

    @Test
    void onWeeklyReviewDue_payloadWithoutMemberOrWithABadWeek_isRefused() {
        assertThatThrownBy(() -> subscriber.onWeeklyReviewDue(event(null, "2026-W50")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onWeeklyReviewDue(event(ada, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onWeeklyReviewDue(event(ada, "2026-W50/../../admin")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> subscriber.onWeeklyReviewDue(event(ada, "2026-W54")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.rows).isEmpty();
    }
}
