package com.edgefromzero.notification.inapp.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * FRM-12 slice B2 against PostgreSQL (skipped without Docker): {@code notification.moderation-queue} tells the
 * Moderators and Administrators of a new Report with flood control, and {@code notification.report-outcome} tells the
 * reporters the outcome and the Administrators of a Ban request; each delivered twice writes nothing more. Accounts,
 * Threads and Replies are test data written straight into {@code identity} and {@code forum}.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class ReportSubscribersIT extends PostgresTestBase {

    @Autowired
    private InProcessEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    private UUID moderator;
    private UUID admin;
    private UUID member;
    private UUID author;
    private String authorHandle;
    private long number;
    private UUID thread;

    @BeforeEach
    void setUp() {
        moderator = account("nmod", "MEMBER", "MODERATOR");
        admin = account("nadm", "MEMBER", "ADMIN");
        member = account("nmem", "MEMBER");
        author = account("naut", "MEMBER");
        authorHandle = jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, author);
        number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        thread = thread(number, "VISIBLE");
    }

    private UUID account(String prefix, String... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, 'ACTIVE', 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix);
        for (var role : roles) {
            jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)", id, role, now);
        }
        return id;
    }

    private UUID thread(long threadNumber, String status) {
        var now = Timestamp.from(clock.instant());
        var category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Risk', 0,"
                        + " '#aabbcc', 'EVERYONE', FALSE)",
                category,
                now,
                now,
                "n-" + category.toString().substring(0, 8));
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, last_reply_at)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, 'sizing-my-risk', ?, ?, 'Sizing my risk', '<p>q</p>', 'q',"
                        + " ?, ?)",
                id,
                now,
                now,
                threadNumber,
                category,
                author,
                status,
                now);
        return id;
    }

    private UUID replyIn(UUID threadId) {
        var now = Timestamp.from(clock.instant());
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, thread_id, number,"
                        + " author_id, body_html, body_text) VALUES (?, ?, ?, 'it', 'it', ?, 3, ?, '<p>r</p>', 'r')",
                id,
                now,
                now,
                threadId,
                author);
        return id;
    }

    private EventEnvelope created(String type, UUID target, boolean hidden) {
        var payload = mapper.createObjectNode()
                .put("reportId", UUID.randomUUID().toString())
                .put("targetType", type)
                .put("targetId", target.toString())
                .put("hidden", hidden);
        return new EventEnvelope(UUID.randomUUID(), "forum.report.created", 1, clock.instant(), "forum", payload);
    }

    private EventEnvelope decided(String type, UUID target, String decision, boolean ban, UUID... reporters) {
        var payload = mapper.createObjectNode()
                .put("targetType", type)
                .put("targetId", target.toString())
                .put("decision", decision)
                .put("banRequested", ban)
                .put("decidedBy", moderator.toString());
        var ids = payload.putArray("reporterIds");
        for (var reporter : reporters) {
            ids.add(reporter.toString());
        }
        return new EventEnvelope(UUID.randomUUID(), "forum.report.decided", 1, clock.instant(), "forum", payload);
    }

    private List<Map<String, Object>> rows(UUID user) {
        return jdbc.queryForList(
                "SELECT type, title, link, source_event_id FROM notification.notifications WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                user);
    }

    @Test
    void moderationQueue_tellsModeratorsAndAdministratorsOnce_evenDeliveredTwice() {
        var event = created("THREAD", thread, false);

        events.deliverTo(ModerationQueueSubscriber.NAME, event);
        events.deliverTo(ModerationQueueSubscriber.NAME, event);

        for (var staff : List.of(moderator, admin)) {
            var rows = rows(staff);
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).get("type")).isEqualTo("MODERATION_QUEUE");
            assertThat(rows.get(0).get("title")).isEqualTo("New report about Sizing my risk");
            assertThat(rows.get(0).get("link")).isEqualTo("/admin/moderation?target=THREAD:" + thread);
            assertThat(rows.get(0).get("source_event_id")).isEqualTo(event.eventId());
        }
        assertThat(rows(member)).isEmpty();
        assertThat(rows(author)).isEmpty();
    }

    @Test
    void moderationQueue_floodControl_skipsAnUnreadRowWithTheLink_unlessTheReportHidTheTarget() {
        var reply = replyIn(thread);
        events.deliverTo(ModerationQueueSubscriber.NAME, created("REPLY", reply, false));
        events.deliverTo(ModerationQueueSubscriber.NAME, created("REPLY", reply, false));
        assertThat(rows(moderator)).hasSize(1);
        assertThat(rows(moderator).get(0).get("title")).isEqualTo("New report about a reply in Sizing my risk");

        events.deliverTo(ModerationQueueSubscriber.NAME, created("REPLY", reply, true));
        assertThat(rows(moderator)).hasSize(2);
        assertThat(rows(moderator).get(1).get("title"))
                .isEqualTo("Hidden by reports, waiting for review: a reply in Sizing my risk");

        jdbc.update(
                "UPDATE notification.notifications SET read_at = ? WHERE user_id = ?",
                Timestamp.from(clock.instant()),
                moderator);
        events.deliverTo(ModerationQueueSubscriber.NAME, created("REPLY", reply, false));
        assertThat(rows(moderator)).hasSize(3);
    }

    @Test
    void moderationQueue_memberTarget_namesTheHandle() {
        events.deliverTo(ModerationQueueSubscriber.NAME, created("MEMBER", author, false));

        assertThat(rows(admin).get(0).get("title")).isEqualTo("New report about @" + authorHandle);
        assertThat(rows(admin).get(0).get("link")).isEqualTo("/admin/moderation?target=MEMBER:" + author);
    }

    @Test
    void reportOutcome_tellsEachReporter_onceEvenDeliveredTwice() {
        var event = decided("THREAD", thread, "DISMISSED", false, member, admin);

        events.deliverTo(ReportOutcomeSubscriber.NAME, event);
        events.deliverTo(ReportOutcomeSubscriber.NAME, event);

        var rows = rows(member);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("type")).isEqualTo("REPORT_OUTCOME");
        assertThat(rows.get(0).get("title")).isEqualTo("Your report about Sizing my risk was reviewed: no action");
        assertThat(rows.get(0).get("link")).isEqualTo("/forum/t/" + number + "/sizing-my-risk");
        assertThat(rows(admin)).extracting(r -> r.get("type")).containsExactly("REPORT_OUTCOME");
        assertThat(rows(moderator)).isEmpty();
        assertThat(rows(author)).isEmpty();
    }

    @Test
    void reportOutcome_hiddenContentWithBanRequest_tellsReportersAndAdministrators() {
        var hiddenNumber = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        var hidden = thread(hiddenNumber, "HIDDEN");
        var event = decided("THREAD", hidden, "HIDDEN", true, member);

        events.deliverTo(ReportOutcomeSubscriber.NAME, event);
        events.deliverTo(ReportOutcomeSubscriber.NAME, event);

        assertThat(rows(member)).hasSize(1);
        assertThat(rows(member).get(0).get("title"))
                .isEqualTo("Your report about Sizing my risk was reviewed: content hidden");
        assertThat(rows(member).get(0).get("link")).isEqualTo("/forum");
        var adminRows = rows(admin);
        assertThat(adminRows).hasSize(1);
        assertThat(adminRows.get(0).get("type")).isEqualTo("MODERATION_QUEUE");
        assertThat(adminRows.get(0).get("title")).isEqualTo("Ban requested for @" + authorHandle);
        assertThat(adminRows.get(0).get("link")).isEqualTo("/admin/users/" + author);
        assertThat(rows(moderator)).isEmpty();
    }

    @Test
    void reportOutcome_replyAndMemberTargets_linkToTheReplyAndTheProfile() {
        var reply = replyIn(thread);
        events.deliverTo(ReportOutcomeSubscriber.NAME, decided("REPLY", reply, "DELETED", false, member));
        events.deliverTo(ReportOutcomeSubscriber.NAME, decided("MEMBER", author, "AUTHOR_MUTED", false, member));

        var rows = rows(member);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("title"))
                .isEqualTo("Your report about a reply in Sizing my risk was reviewed: content removed");
        assertThat(rows.get(0).get("link")).isEqualTo("/forum/t/" + number + "/sizing-my-risk#reply-3");
        assertThat(rows.get(1).get("title"))
                .isEqualTo("Your report about @" + authorHandle + " was reviewed: action taken against the author");
        assertThat(rows.get(1).get("link")).isEqualTo("/members/" + authorHandle);
    }
}
