package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * JRN-11 slice B against PostgreSQL (skipped without Docker): {@code notification.weekly-review-due} writes one
 * {@code WEEKLY_REVIEW_DUE} row per event, also when delivered twice ({@code notifications_source_uq} and the inbox),
 * and no email.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class WeeklyReviewDueSubscriberIT extends PostgresTestBase {

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    @Test
    void onWeeklyReviewDue_deliveredTwice_writesOneInAppNotificationWithTheLink() {
        var ada = UUID.randomUUID();
        var payload = mapper.createObjectNode()
                .put("reviewId", UUID.randomUUID().toString())
                .put("userId", ada.toString())
                .put("isoWeek", "2026-W50");
        var event = new EventEnvelope(
                UUID.randomUUID(), "journal.weekly-review.due", 1, clock.instant(), "journal", payload);

        events.deliverTo(WeeklyReviewDueSubscriber.NAME, event);
        events.deliverTo(WeeklyReviewDueSubscriber.NAME, event);

        var rows = jdbc.queryForList(
                "SELECT type, title, link, source_event_id FROM notification.notifications WHERE user_id = ?", ada);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.get("type")).isEqualTo("WEEKLY_REVIEW_DUE");
            assertThat(row.get("title")).isEqualTo("Your weekly review for 2026-W50 is ready");
            assertThat(row.get("link")).isEqualTo("/journal/reviews/2026-W50");
            assertThat(row.get("source_event_id")).isEqualTo(event.eventId());
        });
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.email_deliveries WHERE user_id = ?", Integer.class, ada))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.inbox_events WHERE event_id = ?",
                        Integer.class,
                        event.eventId()))
                .isEqualTo(1);
    }
}
