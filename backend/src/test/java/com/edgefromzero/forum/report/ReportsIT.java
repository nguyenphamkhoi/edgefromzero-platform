package com.edgefromzero.forum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.facade.ReportTargets;
import com.edgefromzero.forum.report.application.ReportStore;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * FRM-12 slice A against PostgreSQL (skipped without Docker): filing Reports with every refusal, the automatic hide by
 * three trusted reporters and its restore by a dismissal, the Moderation queue and its item with and without
 * {@code REPORT_READ}, each decision with its refusals, two Moderators deciding at once, the events and audit entries,
 * the account deletion, the data export and the upheld counts.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ReportsIT extends PostgresTestBase {

    private static final String REPORTS = "/api/v1/forum/reports";
    private static final String QUEUE = "/api/v1/admin/moderation/queue";
    private static final String PUBLIC = "/api/v1/public/forum/threads";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private Clock clock;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private ForumDataExporter exporter;

    @Autowired
    private ReportStore store;

    @Autowired
    private ReportTargets targets;

    private TestTokens tokens;
    private String tag;
    private UUID ada;
    private UUID bob;
    private UUID cat;
    private UUID dan;
    private UUID moderator;
    private String moderatorHandle;
    private UUID category;
    private long thread;
    private UUID threadId;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", 0, Role.MEMBER);
        bob = account("bob", 2, Role.MEMBER);
        cat = account("cat", 2, Role.MEMBER);
        dan = account("dan", 2, Role.MEMBER);
        moderator = account("mod", 0, Role.MEMBER, Role.MODERATOR);
        moderatorHandle =
                jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, moderator);
        category = category("r-" + tag);
        thread = startThread(ada, "Where do you put your stop " + tag);
        threadId = threadId(thread);
    }

    // --- fixtures

    private UUID account(String prefix, int trustLevel, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, ?)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                now,
                trustLevel);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private void mute(UUID user) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE', 'Seeded', ?, 'it')",
                UUID.randomUUID(),
                now,
                now,
                user,
                Timestamp.from(clock.instant().plus(Duration.ofDays(3))));
    }

    private UUID category(String slug) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', false)",
                id,
                now,
                now,
                slug,
                "Cat " + slug);
        return id;
    }

    private long startThread(UUID author, String title) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", "<p>A question</p>");
        return read(send(post("/api/v1/forum/threads"), member(author), body).andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private UUID reply(UUID author, long threadNumber) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>Buy my signals now</p>");
        var number = read(send(post("/api/v1/forum/threads/" + threadNumber + "/replies"), member(author), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?",
                UUID.class,
                threadId(threadNumber),
                number);
    }

    private UUID threadId(long number) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private String moderatorWithoutMfa() {
        return "Bearer " + tokens.of(moderator, true, false, Role.MEMBER, Role.MODERATOR);
    }

    /** A staff token with the queue but without {@code REPORT_READ}. */
    private String queueOnly() {
        return "Bearer " + tokens.custom(moderator, List.of("MEMBER", "MODERATOR"), List.of("MODERATION_QUEUE"), true);
    }

    private JsonNode report(String type, UUID target, String reason, String text) {
        var body = mapper.createObjectNode()
                .put("targetType", type)
                .put("targetId", target.toString())
                .put("reason", reason);
        if (text != null) {
            body.put("text", text);
        }
        return body;
    }

    private UUID file(UUID reporter, String type, UUID target) throws Exception {
        return UUID.fromString(read(send(post(REPORTS), member(reporter), report(type, target, "SPAM", null))
                        .andExpect(status().isCreated()))
                .get("id")
                .asText());
    }

    private JsonNode decision(String decision, Boolean banRequest) {
        var body = mapper.createObjectNode().put("decision", decision);
        if (banRequest != null) {
            body.put("banRequest", banRequest);
        }
        return body;
    }

    private static String item(String type, UUID id) {
        return QUEUE + "/" + type + "/" + id;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private List<JsonNode> outbox(String type, String key, String value) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = ? AND payload ->> ? = ?"
                        + " ORDER BY created_at, id",
                String.class,
                type,
                key,
                value);
        var events = new ArrayList<JsonNode>();
        for (var row : rows) {
            events.add(mapper.readTree(row));
        }
        return events;
    }

    private List<JsonNode> audit(UUID targetId) throws Exception {
        return outbox("forum.audit.recorded", "targetId", targetId.toString());
    }

    private static JsonNode action(List<JsonNode> entries, String action) {
        return entries.stream()
                .filter(e -> action.equals(e.get("action").asText()))
                .findFirst()
                .orElseThrow();
    }

    private Map<String, Object> row(UUID reportId) {
        return jdbc.queryForMap("SELECT * FROM forum.reports WHERE id = ?", reportId);
    }

    private String threadStatus(UUID id) {
        return jdbc.queryForObject("SELECT status FROM forum.threads WHERE id = ?", String.class, id);
    }

    // --- POST /api/v1/forum/reports

    @Test
    void threadAndReplyPages_giveTheIdsAReportTargets() throws Exception {
        var replyId = reply(cat, thread);

        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(threadId.toString()));
        send(get(PUBLIC + "/" + thread + "/replies"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(replyId.toString()));
    }

    @Test
    void reportContent_thread_storesAnOpenReportAndPublishesWithoutText() throws Exception {
        var id = UUID.fromString(read(send(
                                post(REPORTS),
                                member(bob),
                                report("THREAD", threadId, "OTHER", "  Copied from my own blog  "))
                        .andExpect(status().isCreated()))
                .get("id")
                .asText());

        var row = row(id);
        assertThat(row.get("status")).isEqualTo("OPEN");
        assertThat(row.get("reporter_id")).isEqualTo(bob);
        assertThat(row.get("text")).isEqualTo("Copied from my own blog");
        assertThat(row.get("hid_target")).isEqualTo(false);
        var created = outbox("forum.report.created", "reportId", id.toString());
        assertThat(created).hasSize(1);
        assertThat(created.get(0).get("targetType").asText()).isEqualTo("THREAD");
        assertThat(created.get(0).get("targetId").asText()).isEqualTo(threadId.toString());
        assertThat(created.get(0).get("hidden").asBoolean()).isFalse();
        assertThat(created.get(0).has("text")).isFalse();
        assertThat(created.get(0).toString()).doesNotContain("Copied");
    }

    @Test
    void reportContent_replyAndMember_mutedReporterStillReports() throws Exception {
        var replyId = reply(cat, thread);
        mute(bob);

        file(bob, "REPLY", replyId);
        file(bob, "MEMBER", cat);

        assertThat(store.openReporters(com.edgefromzero.forum.report.domain.ReportTargetType.REPLY, replyId))
                .containsExactly(bob);
    }

    @Test
    void reportContent_invalid_isValidationFailed() throws Exception {
        send(post(REPORTS), member(bob), report("THREAD", threadId, "OTHER", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REPORTS), member(bob), report("THREAD", threadId, "SPAM", "x".repeat(501)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REPORTS), member(bob), mapper.createObjectNode().put("targetType", "THREAD"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(REPORTS), member(bob), report("POST", threadId, "SPAM", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        assertThat(store.anyFor(com.edgefromzero.forum.report.domain.ReportTargetType.THREAD, threadId))
                .isFalse();
    }

    @Test
    void reportContent_withoutParticipation_isForbiddenOrUnauthenticated() throws Exception {
        send(post(REPORTS), null, report("THREAD", threadId, "SPAM", null)).andExpect(status().isUnauthorized());
        var unverified = "Bearer " + tokens.of(bob, false, false, Role.MEMBER);
        send(post(REPORTS), unverified, report("THREAD", threadId, "SPAM", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void reportContent_absentHiddenOrDeletedTarget_isNotFound() throws Exception {
        send(post(REPORTS), member(bob), report("THREAD", UUID.randomUUID(), "SPAM", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(post(REPORTS), member(bob), report("MEMBER", UUID.randomUUID(), "SPAM", null))
                .andExpect(status().isNotFound());
        var replyId = reply(cat, thread);
        jdbc.update(
                "UPDATE forum.replies SET deleted_at = ?, body_html = '', body_text = '' WHERE id = ?",
                Timestamp.from(clock.instant()),
                replyId);
        send(post(REPORTS), member(bob), report("REPLY", replyId, "SPAM", null)).andExpect(status().isNotFound());

        var other = reply(cat, thread);
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE id = ?", threadId);
        send(post(REPORTS), member(bob), report("THREAD", threadId, "SPAM", null))
                .andExpect(status().isNotFound());
        send(post(REPORTS), member(bob), report("REPLY", other, "SPAM", null)).andExpect(status().isNotFound());
    }

    @Test
    void reportContent_ownContentOrSelf_isReportOwnTarget() throws Exception {
        send(post(REPORTS), member(ada), report("THREAD", threadId, "SPAM", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_OWN_TARGET"));
        var replyId = reply(bob, thread);
        send(post(REPORTS), member(bob), report("REPLY", replyId, "SPAM", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_OWN_TARGET"));
        send(post(REPORTS), member(bob), report("MEMBER", bob, "ABUSE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_OWN_TARGET"));
    }

    @Test
    void reportContent_secondOpenReport_isReportAlreadyOpen_untilDecided() throws Exception {
        file(bob, "THREAD", threadId);

        send(post(REPORTS), member(bob), report("THREAD", threadId, "ABUSE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_ALREADY_OPEN"));

        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk());
        file(bob, "THREAD", threadId);
    }

    @Test
    void reportContent_eleventhInAnHour_isRateLimitedWithRetryAfter() throws Exception {
        var at = Timestamp.from(clock.instant().minus(Duration.ofMinutes(30)));
        for (var i = 0; i < 10; i++) {
            jdbc.update(
                    "INSERT INTO forum.reports (id, created_at, updated_at, created_by, updated_by, target_type,"
                            + " target_id, reporter_id, reason, status, decided_by, decided_at, decision) VALUES (?, ?,"
                            + " ?, 'it', 'it', 'MEMBER', ?, ?, 'SPAM', 'DISMISSED', ?, ?, 'DISMISS')",
                    UUID.randomUUID(),
                    at,
                    at,
                    UUID.randomUUID(),
                    dan,
                    moderator,
                    at);
        }

        send(post(REPORTS), member(dan), report("THREAD", threadId, "SPAM", null))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        var retry = Long.parseLong(send(post(REPORTS), member(dan), report("THREAD", threadId, "SPAM", null))
                .andReturn()
                .getResponse()
                .getHeader("Retry-After"));
        assertThat(retry).isBetween(1700L, 1802L);
    }

    // --- the automatic hide

    @Test
    void autoHide_threeTrustedReporters_hideTheThread_dismissRestoresIt() throws Exception {
        file(bob, "THREAD", threadId);
        file(cat, "THREAD", threadId);
        assertThat(threadStatus(threadId)).isEqualTo("VISIBLE");
        var third = file(dan, "THREAD", threadId);

        assertThat(threadStatus(threadId)).isEqualTo("HIDDEN");
        assertThat(row(third).get("hid_target")).isEqualTo(true);
        assertThat(outbox("forum.report.created", "reportId", third.toString())
                        .get(0)
                        .get("hidden")
                        .asBoolean())
                .isTrue();
        send(get(PUBLIC + "/" + thread), null, null).andExpect(status().isNotFound());
        var hidden = audit(threadId).get(0);
        assertThat(hidden.get("action").asText()).isEqualTo("thread.hidden");
        assertThat(hidden.get("actorLabel").asText()).isEqualTo("system");
        assertThat(hidden.get("actorId").isNull()).isTrue();
        assertThat(hidden.get("after").get("reason").asText()).isEqualTo("reports");

        send(get(item("THREAD", threadId)), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.state").value("HIDDEN"))
                .andExpect(jsonPath("$.reports.length()").value(3))
                .andExpect(jsonPath("$.reports[2].hidTarget").value(true));

        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("DISMISS"))
                .andExpect(jsonPath("$.closedReports").value(3));

        assertThat(threadStatus(threadId)).isEqualTo("VISIBLE");
        send(get(PUBLIC + "/" + thread), null, null).andExpect(status().isOk());
        var entries = audit(threadId);
        assertThat(entries)
                .extracting(e -> e.get("action").asText())
                .containsExactlyInAnyOrder("thread.hidden", "thread.restored", "report.decided");
        assertThat(action(entries, "thread.restored").get("actorLabel").asText())
                .isEqualTo(moderatorHandle);
        var decided = action(entries, "report.decided");
        assertThat(decided.get("actorId").asText()).isEqualTo(moderator.toString());
        assertThat(decided.get("targetType").asText()).isEqualTo("thread");
        assertThat(decided.get("after").get("decision").asText()).isEqualTo("DISMISS");
        assertThat(decided.get("after").get("banRequested").asBoolean()).isFalse();
        assertThat(decided.get("after").get("closedReports").asInt()).isEqualTo(3);
        var event =
                outbox("forum.report.decided", "targetId", threadId.toString()).get(0);
        assertThat(event.get("decision").asText()).isEqualTo("DISMISSED");
        assertThat(event.get("decidedBy").asText()).isEqualTo(moderator.toString());
        var reporters = new ArrayList<String>();
        event.get("reporterIds").forEach(node -> reporters.add(node.asText()));
        assertThat(reporters).containsExactlyInAnyOrder(bob.toString(), cat.toString(), dan.toString());
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT status FROM forum.reports WHERE target_id = ?", String.class, threadId))
                .containsExactly("DISMISSED");
    }

    @Test
    void autoHide_reportsFromLowTrustLevels_orOnAMember_hideNothing() throws Exception {
        var low1 = account("lo", 1, Role.MEMBER);
        var low2 = account("lp", 0, Role.MEMBER);
        file(bob, "THREAD", threadId);
        file(low1, "THREAD", threadId);
        file(low2, "THREAD", threadId);
        assertThat(threadStatus(threadId)).isEqualTo("VISIBLE");

        var target = account("tgt", 0, Role.MEMBER);
        file(bob, "MEMBER", target);
        file(cat, "MEMBER", target);
        var third = file(dan, "MEMBER", target);
        assertThat(row(third).get("hid_target")).isEqualTo(false);
    }

    @Test
    void autoHide_reply_hidesTheReply_moderatorHiddenContentStaysHiddenOnDismiss() throws Exception {
        var replyId = reply(ada, thread);
        file(bob, "REPLY", replyId);
        file(cat, "REPLY", replyId);
        file(dan, "REPLY", replyId);
        assertThat(jdbc.queryForObject("SELECT status FROM forum.replies WHERE id = ?", String.class, replyId))
                .isEqualTo("HIDDEN");
        assertThat(audit(replyId).get(0).get("action").asText()).isEqualTo("reply.hidden");

        // A Thread a Moderator hid itself is not restored by a dismissal of Reports that did not hide it.
        file(bob, "THREAD", threadId);
        send(post("/api/v1/admin/forum/threads/" + thread + "/hide"), moderator(), null)
                .andExpect(status().isOk());
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk());
        assertThat(threadStatus(threadId)).isEqualTo("HIDDEN");
    }

    // --- GET the queue and an item

    @Test
    void listModerationQueue_oldestFirst_groupedPerTarget_filteredByType() throws Exception {
        var replyId = reply(cat, thread);
        file(bob, "THREAD", threadId);
        send(post(REPORTS), member(cat), report("THREAD", threadId, "ABUSE", null))
                .andExpect(status().isCreated());
        file(bob, "REPLY", replyId);
        file(bob, "MEMBER", cat);

        var page = read(send(get(QUEUE).param("size", "100"), moderator(), null).andExpect(status().isOk()));
        var mine = new ArrayList<JsonNode>();
        page.get("items").forEach(node -> {
            var id = node.get("targetId").asText();
            if (id.equals(threadId.toString()) || id.equals(replyId.toString()) || id.equals(cat.toString())) {
                mine.add(node);
            }
        });
        assertThat(mine).extracting(n -> n.get("targetType").asText()).containsExactly("THREAD", "REPLY", "MEMBER");
        var first = mine.get(0);
        assertThat(first.get("kind").asText()).isEqualTo("REPORT");
        assertThat(first.get("reportCount").asLong()).isEqualTo(2);
        assertThat(first.get("snippet").asText()).isEqualTo("Where do you put your stop " + tag);
        assertThat(first.get("authorHandle").asText()).startsWith("ada");
        assertThat(first.get("hidden").asBoolean()).isFalse();
        assertThat(first.get("reasons").toString()).isEqualTo("[\"SPAM\",\"ABUSE\"]");
        assertThat(mine.get(1).get("snippet").asText()).isEqualTo("Buy my signals now");
        assertThat(mine.get(2).get("snippet").asText()).isEqualTo("Name cat");
        assertThat(mine.get(2).get("authorHandle").asText()).startsWith("cat");
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(3);

        var members = read(send(get(QUEUE).param("targetType", "MEMBER").param("size", "100"), moderator(), null)
                .andExpect(status().isOk()));
        members.get("items")
                .forEach(node -> assertThat(node.get("targetType").asText()).isEqualTo("MEMBER"));
    }

    @Test
    void listModerationQueue_cases_validationForbidden() throws Exception {
        send(get(QUEUE).param("size", "101"), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(QUEUE).param("page", "-1"), moderator(), null).andExpect(status().isBadRequest());
        send(get(QUEUE), member(bob), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get(QUEUE), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(get(QUEUE), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void getModerationQueueItem_withReportRead_showsReportersAndTexts_withoutItHidesThem() throws Exception {
        send(post(REPORTS), member(bob), report("THREAD", threadId, "OTHER", "Copied word for word"))
                .andExpect(status().isCreated());

        send(get(item("THREAD", threadId)), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("REPORT"))
                .andExpect(jsonPath("$.target.state").value("VISIBLE"))
                .andExpect(jsonPath("$.target.threadNumber").value(thread))
                .andExpect(jsonPath("$.target.title").value("Where do you put your stop " + tag))
                .andExpect(jsonPath("$.target.bodyHtml").value("<p>A question</p>"))
                .andExpect(jsonPath("$.target.authorId").value(ada.toString()))
                .andExpect(jsonPath("$.reports[0].reason").value("OTHER"))
                .andExpect(jsonPath("$.reports[0].text").value("Copied word for word"))
                .andExpect(jsonPath("$.reports[0].reporterId").value(bob.toString()));

        send(get(item("THREAD", threadId)), queueOnly(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reports[0].reason").value("OTHER"))
                .andExpect(jsonPath("$.reports[0].text").isEmpty())
                .andExpect(jsonPath("$.reports[0].reporterId").isEmpty())
                .andExpect(jsonPath("$.reports[0].reporterHandle").isEmpty());
    }

    @Test
    void getModerationQueueItem_cases_forbiddenNotFound() throws Exception {
        send(get(item("THREAD", threadId)), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        file(bob, "THREAD", threadId);
        send(get(item("THREAD", threadId)), member(cat), null).andExpect(status().isForbidden());
        send(get(item("THREAD", threadId)), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    // --- POST the decision

    @Test
    void decideReports_hideWithBanRequest_hidesAndPublishes() throws Exception {
        file(bob, "THREAD", threadId);
        file(cat, "THREAD", threadId);

        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("HIDE", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("HIDE"))
                .andExpect(jsonPath("$.closedReports").value(2));

        assertThat(threadStatus(threadId)).isEqualTo("HIDDEN");
        var event =
                outbox("forum.report.decided", "targetId", threadId.toString()).get(0);
        assertThat(event.get("decision").asText()).isEqualTo("HIDDEN");
        assertThat(event.get("banRequested").asBoolean()).isTrue();
        assertThat(audit(threadId))
                .extracting(e -> e.get("action").asText())
                .containsExactlyInAnyOrder("thread.hidden", "report.decided");
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT status || '/' || decision FROM forum.reports WHERE target_id = ?",
                        String.class,
                        threadId))
                .containsExactly("UPHELD/HIDE");
        send(get(item("THREAD", threadId)), moderator(), null).andExpect(status().isNotFound());
    }

    @Test
    void decideReports_deleteReplyAndThread_softDeletes() throws Exception {
        var replyId = reply(cat, thread);
        file(bob, "REPLY", replyId);
        send(post(item("REPLY", replyId) + "/decision"), moderator(), decision("DELETE", null))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_at IS NOT NULL FROM forum.replies WHERE id = ?", Boolean.class, replyId))
                .isTrue();
        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(jsonPath("$.replyCount").value(0));
        assertThat(audit(replyId))
                .extracting(e -> e.get("action").asText())
                .containsExactlyInAnyOrder("reply.deleted", "report.decided");

        file(bob, "THREAD", threadId);
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DELETE", true))
                .andExpect(status().isOk());
        send(get(PUBLIC + "/" + thread), null, null).andExpect(status().isNotFound());
        assertThat(outbox("forum.report.decided", "targetId", threadId.toString())
                        .get(0)
                        .get("decision")
                        .asText())
                .isEqualTo("DELETED");
        assertThat(audit(threadId))
                .extracting(e -> e.get("action").asText())
                .containsExactlyInAnyOrder("thread.deleted", "report.decided");
    }

    @Test
    void decideReports_muteAuthor_needsAnActiveMute() throws Exception {
        var replyId = reply(cat, thread);
        file(bob, "REPLY", replyId);

        send(post(item("REPLY", replyId) + "/decision"), moderator(), decision("MUTE_AUTHOR", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AUTHOR_NOT_MUTED"));
        assertThat(audit(replyId)).isEmpty();

        mute(cat);
        send(post(item("REPLY", replyId) + "/decision"), moderator(), decision("MUTE_AUTHOR", false))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT status FROM forum.replies WHERE id = ?", String.class, replyId))
                .isEqualTo("HIDDEN");
        assertThat(outbox("forum.report.decided", "targetId", replyId.toString())
                        .get(0)
                        .get("decision")
                        .asText())
                .isEqualTo("AUTHOR_MUTED");

        file(bob, "MEMBER", cat);
        send(post(item("MEMBER", cat) + "/decision"), moderator(), decision("MUTE_AUTHOR", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closedReports").value(1));
        assertThat(audit(cat).get(0).get("targetType").asText()).isEqualTo("user");
    }

    @Test
    void decideReports_notAllowed_memberHiddenOrDeleted_systemThreadAuthorBased() throws Exception {
        file(bob, "MEMBER", cat);
        send(post(item("MEMBER", cat) + "/decision"), moderator(), decision("HIDE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_NOT_ALLOWED"));
        send(post(item("MEMBER", cat) + "/decision"), moderator(), decision("DELETE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_NOT_ALLOWED"));

        file(bob, "THREAD", threadId);
        jdbc.update("UPDATE forum.threads SET author_id = NULL, post_id = ? WHERE id = ?", UUID.randomUUID(), threadId);
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("MUTE_AUTHOR", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_NOT_ALLOWED"));
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("HIDE", true))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_NOT_ALLOWED"));
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DELETE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DECISION_NOT_ALLOWED"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.reports WHERE target_id = ? AND status = 'OPEN'",
                        Integer.class,
                        threadId))
                .isEqualTo(1);
    }

    @Test
    void decideReports_cases_validationForbiddenNotFound() throws Exception {
        file(bob, "THREAD", threadId);
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DISMISS", true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(item("THREAD", threadId) + "/decision"), moderator(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(item("THREAD", threadId) + "/decision"), member(bob), decision("HIDE", null))
                .andExpect(status().isForbidden());
        send(post(item("THREAD", threadId) + "/decision"), moderatorWithoutMfa(), decision("HIDE", null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post(item("THREAD", threadId) + "/decision"), queueOnly(), decision("HIDE", null))
                .andExpect(status().isForbidden());
        send(post(item("THREAD", UUID.randomUUID()) + "/decision"), moderator(), decision("HIDE", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(threadStatus(threadId)).isEqualTo("VISIBLE");
    }

    @Test
    void decideReports_twice_isReportsAlreadyDecided() throws Exception {
        file(bob, "THREAD", threadId);
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk());
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("HIDE", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORTS_ALREADY_DECIDED"));
        assertThat(threadStatus(threadId)).isEqualTo("VISIBLE");
    }

    @Test
    void decideReports_twoModeratorsAtOnce_oneWinsOneIsAlreadyDecided() throws Exception {
        file(bob, "MEMBER", cat);
        file(dan, "MEMBER", cat);
        var other = account("mo2", 0, Role.MEMBER, Role.MODERATOR);
        var tokenA = moderator();
        var tokenB = "Bearer " + tokens.of(other, true, true, Role.MEMBER, Role.MODERATOR);
        var body = mapper.writeValueAsString(decision("DISMISS", null));
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return decide(tokenA, body);
            });
            var second = pool.submit(() -> {
                start.await();
                return decide(tokenB, body);
            });
            start.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(outbox("forum.report.decided", "targetId", cat.toString())).hasSize(1);
        assertThat(jdbc.queryForList(
                        "SELECT DISTINCT decided_by FROM forum.reports WHERE target_id = ?", UUID.class, cat))
                .hasSize(1);
    }

    private int decide(String token, String body) throws Exception {
        return mvc.perform(post(item("MEMBER", cat) + "/decision")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    // --- account deletion, export, upheld counts, the facade

    @Test
    void accountDeletion_deletesOpenReportsFiled_keepsDecidedOnes_twiceHasNoExtraEffect() throws Exception {
        var replyId = reply(cat, thread);
        var decided = file(bob, "REPLY", replyId);
        send(post(item("REPLY", replyId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk());
        var open = file(bob, "THREAD", threadId);
        var someoneElse = file(cat, "THREAD", threadId);
        var event = new EventEnvelope(
                UUID.randomUUID(),
                "identity.user.deleted",
                1,
                clock.instant(),
                "identity",
                mapper.createObjectNode().put("userId", bob.toString()));

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.reports WHERE id = ?", Integer.class, open))
                .isZero();
        assertThat(row(decided).get("status")).isEqualTo("DISMISSED");
        assertThat(row(someoneElse).get("status")).isEqualTo("OPEN");
    }

    @Test
    void export_listsTheReportsTheMemberFiled() throws Exception {
        send(post(REPORTS), member(bob), report("THREAD", threadId, "OTHER", "Copied word for word"))
                .andExpect(status().isCreated());

        var reports = (List<?>) ((Map<?, ?>) exporter.export(bob).data()).get("reports");
        assertThat(reports).hasSize(1);
        var exported = (ReportStore.ExportedReport) reports.get(0);
        assertThat(exported.reason().name()).isEqualTo("OTHER");
        assertThat(exported.text()).isEqualTo("Copied word for word");
        assertThat(exported.status().name()).isEqualTo("OPEN");
        assertThat((List<?>) ((Map<?, ?>) exporter.export(ada).data()).get("reports"))
                .isEmpty();
    }

    @Test
    void upheldAgainst_countsDecisionsNotReports_perAuthor() throws Exception {
        var replyId = reply(cat, thread);
        file(bob, "REPLY", replyId);
        file(bob, "THREAD", threadId);
        file(cat, "THREAD", threadId);
        send(post(item("THREAD", threadId) + "/decision"), moderator(), decision("HIDE", null))
                .andExpect(status().isOk());
        send(post(item("REPLY", replyId) + "/decision"), moderator(), decision("DISMISS", null))
                .andExpect(status().isOk());
        file(dan, "MEMBER", cat);
        mute(cat);
        send(post(item("MEMBER", cat) + "/decision"), moderator(), decision("MUTE_AUTHOR", null))
                .andExpect(status().isOk());

        assertThat(store.upheldAgainst(Set.of(ada, cat, bob))).isEqualTo(Map.of(ada, 1L, cat, 1L));
        assertThat(store.upheldAgainst(Set.of())).isEmpty();
    }

    @Test
    void reportTargets_threadOfAThreadOrReply_whateverItsStatus() throws Exception {
        var replyId = reply(cat, thread);
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE id = ?", threadId);

        var ofThread = targets.threadOf("THREAD", threadId).orElseThrow();
        assertThat(ofThread.title()).isEqualTo("Where do you put your stop " + tag);
        assertThat(ofThread.number()).isEqualTo(thread);
        assertThat(ofThread.visible()).isFalse();
        assertThat(ofThread.replyNumber()).isNull();
        assertThat(ofThread.authorId()).isEqualTo(ada);
        var ofReply = targets.threadOf("REPLY", replyId).orElseThrow();
        assertThat(ofReply.replyNumber()).isEqualTo(1);
        assertThat(ofReply.authorId()).isEqualTo(cat);
        assertThat(targets.threadOf("MEMBER", cat)).isEmpty();
        assertThat(targets.threadOf("POST", threadId)).isEmpty();
        assertThat(targets.threadOf("THREAD", UUID.randomUUID())).isEmpty();
    }
}
