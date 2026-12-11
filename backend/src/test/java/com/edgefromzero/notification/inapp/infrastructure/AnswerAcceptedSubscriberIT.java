package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * FRM-07 slice B against PostgreSQL (skipped without Docker): {@code notification.answer-accepted} writes one
 * {@code ANSWER_ACCEPTED} row per event through the real {@code ThreadDirectory}, also when delivered twice, and none for
 * a hidden Thread. The Thread rows are test data written straight into {@code forum}.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class AnswerAcceptedSubscriberIT extends PostgresTestBase {

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    private UUID thread(long number, String status) {
        var now = Timestamp.from(clock.instant());
        var category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Questions', 0,"
                        + " '#aabbcc', 'EVERYONE', TRUE)",
                category,
                now,
                now,
                "q-" + category.toString().substring(0, 8));
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, last_reply_at)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, 'where-is-my-stop', ?, ?, 'Where is my stop?', '<p>q</p>',"
                        + " 'q', ?, ?)",
                id,
                now,
                now,
                number,
                category,
                UUID.randomUUID(),
                status,
                now);
        return id;
    }

    private long nextNumber() {
        return jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
    }

    private EventEnvelope accepted(UUID threadId, UUID replyAuthor) {
        var payload = mapper.createObjectNode()
                .put("threadId", threadId.toString())
                .put("replyId", UUID.randomUUID().toString())
                .put("replyNumber", 4)
                .put("replyAuthorId", replyAuthor.toString())
                .put("acceptedBy", UUID.randomUUID().toString());
        return new EventEnvelope(UUID.randomUUID(), "forum.answer.accepted", 1, clock.instant(), "forum", payload);
    }

    @Test
    void onAnswerAccepted_deliveredTwice_writesOneNotificationWithTheLink() {
        var number = nextNumber();
        var bob = UUID.randomUUID();
        var event = accepted(thread(number, "VISIBLE"), bob);

        events.deliverTo(AnswerAcceptedSubscriber.NAME, event);
        events.deliverTo(AnswerAcceptedSubscriber.NAME, event);

        var rows = jdbc.queryForList(
                "SELECT type, title, link, source_event_id FROM notification.notifications WHERE user_id = ?", bob);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("type")).isEqualTo("ANSWER_ACCEPTED");
        assertThat(rows.get(0).get("title")).isEqualTo("Your answer was accepted: Where is my stop?");
        assertThat(rows.get(0).get("link")).isEqualTo("/forum/t/" + number + "/where-is-my-stop#reply-4");
        assertThat(rows.get(0).get("source_event_id")).isEqualTo(event.eventId());
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.inbox_events WHERE event_id = ?",
                        Integer.class,
                        event.eventId()))
                .isEqualTo(1);
    }

    @Test
    void onAnswerAccepted_hiddenThread_notifiesNobody() {
        var bob = UUID.randomUUID();

        events.deliverTo(AnswerAcceptedSubscriber.NAME, accepted(thread(nextNumber(), "HIDDEN"), bob));

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM notification.notifications WHERE user_id = ?", Integer.class, bob))
                .isZero();
    }
}
