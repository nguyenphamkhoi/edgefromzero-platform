package com.edgefromzero.forum.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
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
 * ADM-04 slice A against PostgreSQL (skipped without Docker): the Moderation queue's filters and sort over three
 * reported targets and a pending post, the bulk dismissal with its skipped targets, per-target audit entries and events,
 * and the hidden content list with FRM-08's restore (the hand-overs of FRM-08 and FRM-12).
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ModerationWorkspaceIT extends PostgresTestBase {

    private static final String REPORTS = "/api/v1/forum/reports";
    private static final String QUEUE = "/api/v1/admin/moderation/queue";
    private static final String DISMISS = QUEUE + "/dismiss";
    private static final String HIDDEN = "/api/v1/admin/moderation/hidden";
    private static final String ADMIN_THREADS = "/api/v1/admin/forum/threads/";
    private static final String PUBLIC = "/api/v1/public/forum/threads/";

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

    private TestTokens tokens;
    private String tag;
    private UUID ada;
    private UUID bob;
    private UUID cat;
    private UUID dan;
    private UUID author;
    private UUID moderator;
    private UUID category;
    private Instant start;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", 0, Role.MEMBER);
        bob = account("bob", 2, Role.MEMBER);
        cat = account("cat", 2, Role.MEMBER);
        dan = account("dan", 2, Role.MEMBER);
        author = account("aut", 0, Role.MEMBER, Role.AUTHOR);
        moderator = account("mod", 0, Role.MEMBER, Role.MODERATOR);
        category = category("w-" + tag);
        start = clock.instant();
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

    private long startThread(UUID by, String title) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", "<p>A question about sizing " + tag + "</p>");
        return read(send(post("/api/v1/forum/threads"), member(by), body).andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private int reply(UUID by, long threadNumber, String text) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>" + text + "</p>");
        return read(send(post("/api/v1/forum/threads/" + threadNumber + "/replies"), member(by), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
    }

    private UUID threadId(long number) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);
    }

    private UUID replyId(long threadNumber, int replyNumber) {
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?",
                UUID.class,
                threadId(threadNumber),
                replyNumber);
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String authorToken() {
        return "Bearer " + tokens.of(author, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private String moderatorWithoutMfa() {
        return "Bearer " + tokens.of(moderator, true, false, Role.MEMBER, Role.MODERATOR);
    }

    /** A staff token with the queue but without {@code FORUM_MODERATE}. */
    private String queueOnly() {
        return "Bearer " + tokens.custom(moderator, List.of("MEMBER", "MODERATOR"), List.of("MODERATION_QUEUE"), true);
    }

    private void file(UUID reporter, String type, UUID target, String reason) throws Exception {
        var body = mapper.createObjectNode()
                .put("targetType", type)
                .put("targetId", target.toString())
                .put("reason", reason);
        if ("OTHER".equals(reason)) {
            body.put("text", "Something else entirely");
        }
        send(post(REPORTS), member(reporter), body).andExpect(status().isCreated());
    }

    private Instant firstReport(UUID target) {
        return jdbc.queryForObject(
                        "SELECT min(created_at) FROM forum.reports WHERE target_id = ?", Timestamp.class, target)
                .toInstant();
    }

    private JsonNode targets(Object... typeAndId) {
        var list = mapper.createArrayNode();
        for (var i = 0; i < typeAndId.length; i += 2) {
            list.addObject().put("targetType", (String) typeAndId[i]).put("targetId", typeAndId[i + 1].toString());
        }
        var body = mapper.createObjectNode();
        body.set("targets", list);
        return body;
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

    /** The target ids of the page's items, in order, among {@code ids}. */
    private List<String> ids(JsonNode page, UUID... ids) {
        var wanted = new ArrayList<String>();
        for (var id : ids) {
            wanted.add(id.toString());
        }
        var found = new ArrayList<String>();
        page.get("items").forEach(node -> {
            var id = node.get("targetId").asText();
            if (wanted.contains(id)) {
                found.add(id);
            }
        });
        return found;
    }

    /** A queue page of 100 from this test's start (rows of earlier tests are older), with {@code params} on top. */
    private JsonNode queue(String... params) throws Exception {
        var values = new LinkedHashMap<String, String>();
        values.put("size", "100");
        values.put("from", start.toString());
        for (var i = 0; i < params.length; i += 2) {
            values.put(params[i], params[i + 1]);
        }
        var request = get(QUEUE);
        values.forEach(request::param);
        return read(send(request, moderator(), null).andExpect(status().isOk()));
    }

    private long outboxCount(String type, String key, String value) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM forum.outbox_events WHERE event_type = ? AND payload ->> ? = ?",
                Long.class,
                type,
                key,
                value);
        return count == null ? 0 : count;
    }

    private List<String> auditActions(UUID targetId) {
        return jdbc.queryForList(
                "SELECT payload ->> 'action' FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'targetId' = ? ORDER BY created_at, id",
                String.class,
                targetId.toString());
    }

    private String threadStatus(UUID id) {
        return jdbc.queryForObject("SELECT status FROM forum.threads WHERE id = ?", String.class, id);
    }

    private List<String> reportStatuses(UUID target) {
        return jdbc.queryForList("SELECT DISTINCT status FROM forum.reports WHERE target_id = ?", String.class, target);
    }

    /** Three reported targets (Thread with two Reports, Reply, Member) and a Thread that waits for approval. */
    private record Seeded(UUID thread, UUID reply, UUID member, UUID pending) {}

    private Seeded seedQueue() throws Exception {
        var threadNumber = startThread(ada, "Where do you put your stop " + tag);
        var thread = threadId(threadNumber);
        var reply = replyId(threadNumber, reply(cat, threadNumber, "Buy my signals now " + tag));
        file(bob, "THREAD", thread, "SPAM");
        file(cat, "THREAD", thread, "ABUSE");
        file(bob, "REPLY", reply, "SPAM");
        file(bob, "MEMBER", dan, "OFF_TOPIC");
        var pending = threadId(startThread(ada, "Waiting for approval " + tag));
        jdbc.update(
                "UPDATE forum.threads SET status = 'PENDING_APPROVAL', created_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()),
                pending);
        return new Seeded(thread, reply, dan, pending);
    }

    // --- GET the queue with filters

    @Test
    void listModerationQueue_filtersAndSort_overThreeReportedTargets() throws Exception {
        var s = seedQueue();
        var all = new UUID[] {s.thread(), s.reply(), s.member(), s.pending()};

        var oldest = queue();
        assertThat(ids(oldest, all))
                .containsExactly(
                        s.thread().toString(),
                        s.reply().toString(),
                        s.member().toString(),
                        s.pending().toString());
        assertThat(oldest.get("total").asLong()).isGreaterThanOrEqualTo(4);

        assertThat(ids(queue("sort", "mostReported"), all).get(0))
                .isEqualTo(s.thread().toString());
        assertThat(ids(queue("reason", "ABUSE"), all))
                .containsExactly(s.thread().toString());
        assertThat(ids(queue("reason", "SPAM"), all))
                .containsExactly(s.thread().toString(), s.reply().toString());
        assertThat(ids(queue("minReports", "2"), all))
                .containsExactly(s.thread().toString());
        assertThat(ids(queue("targetType", "REPLY"), all))
                .containsExactly(s.reply().toString());
        assertThat(ids(queue("kind", "REPORT"), all))
                .containsExactly(
                        s.thread().toString(), s.reply().toString(), s.member().toString());
        var pending = queue("kind", "PENDING_APPROVAL");
        assertThat(ids(pending, all)).containsExactly(s.pending().toString());
        pending.get("items")
                .forEach(item -> assertThat(item.get("kind").asText()).isEqualTo("PENDING_APPROVAL"));
        assertThat(ids(queue("kind", "PENDING_APPROVAL", "targetType", "MEMBER"), all))
                .isEmpty();

        var window = queue(
                "from",
                firstReport(s.reply()).toString(),
                "to",
                firstReport(s.member()).toString());
        assertThat(ids(window, all)).containsExactly(s.reply().toString());

        var combined = queue("reason", "SPAM", "targetType", "THREAD", "minReports", "2", "sort", "mostReported");
        assertThat(ids(combined, all)).containsExactly(s.thread().toString());
        var item = combined.get("items").get(0);
        assertThat(item.get("reportCount").asLong()).isEqualTo(2);
        assertThat(item.get("reasons").toString()).isEqualTo("[\"SPAM\",\"ABUSE\"]");
    }

    @Test
    void listModerationQueue_invalidOrForbidden_isRefused() throws Exception {
        for (var param : List.of(
                new String[] {"size", "101"}, new String[] {"minReports", "0"}, new String[] {"sort", "newest"})) {
            send(get(QUEUE).param(param[0], param[1]), moderator(), null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        send(get(QUEUE).param("from", "2026-12-12T10:00:00Z").param("to", "2026-12-12T09:00:00Z"), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(QUEUE).param("reason", "RUDE"), moderator(), null).andExpect(status().isBadRequest());
        send(get(QUEUE).param("from", "yesterday"), moderator(), null).andExpect(status().isBadRequest());
        send(get(QUEUE), member(bob), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get(QUEUE), authorToken(), null).andExpect(status().isForbidden());
        send(get(QUEUE), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    // --- POST the bulk dismissal

    @Test
    void dismissReportsInBulk_twoReportedAndOneDecided_dismissesTwoSkipsTheRest() throws Exception {
        var s = seedQueue();
        var decided = threadId(startThread(ada, "Already decided thread " + tag));
        file(bob, "THREAD", decided, "SPAM");
        send(
                        post(QUEUE + "/THREAD/" + decided + "/decision"),
                        moderator(),
                        mapper.createObjectNode().put("decision", "DISMISS"))
                .andExpect(status().isOk());
        var absent = UUID.randomUUID();

        var result = read(send(
                        post(DISMISS),
                        moderator(),
                        targets(
                                "THREAD", s.thread(),
                                "THREAD", decided,
                                "REPLY", s.reply(),
                                "THREAD", absent,
                                "THREAD", s.pending()))
                .andExpect(status().isOk()));

        assertThat(result.get("dismissed").asInt()).isEqualTo(2);
        var skipped = result.get("skipped");
        assertThat(skipped).hasSize(3);
        assertThat(skipped.get(0).get("targetType").asText()).isEqualTo("THREAD");
        assertThat(skipped.get(0).get("targetId").asText()).isEqualTo(decided.toString());
        assertThat(skipped.get(0).get("code").asText()).isEqualTo("REPORTS_ALREADY_DECIDED");
        assertThat(skipped.get(1).get("targetId").asText()).isEqualTo(absent.toString());
        assertThat(skipped.get(1).get("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(skipped.get(2).get("targetId").asText())
                .isEqualTo(s.pending().toString());
        assertThat(skipped.get(2).get("code").asText()).isEqualTo("NOT_FOUND");

        assertThat(reportStatuses(s.thread())).containsExactly("DISMISSED");
        assertThat(reportStatuses(s.reply())).containsExactly("DISMISSED");
        assertThat(reportStatuses(s.member())).containsExactly("OPEN");
        assertThat(auditActions(s.thread())).containsExactly("report.decided");
        assertThat(auditActions(s.reply())).containsExactly("report.decided");
        assertThat(auditActions(decided)).containsExactly("report.decided");
        assertThat(outboxCount("forum.report.decided", "targetId", s.thread().toString()))
                .isEqualTo(1);
        assertThat(outboxCount("forum.report.decided", "targetId", s.reply().toString()))
                .isEqualTo(1);
        assertThat(outboxCount("forum.report.decided", "targetId", decided.toString()))
                .isEqualTo(1);
        // No summary entry: the Moderator's audit entries are the single decision and the two dismissals.
        assertThat(outboxCount("forum.audit.recorded", "actorId", moderator.toString()))
                .isEqualTo(3);
        assertThat(threadStatus(s.pending())).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void dismissReportsInBulk_refusedTargetInTheMiddle_othersStayDismissed() throws Exception {
        var hiddenNumber = startThread(ada, "Hidden by three reports " + tag);
        var hidden = threadId(hiddenNumber);
        file(bob, "THREAD", hidden, "SPAM");
        file(cat, "THREAD", hidden, "SPAM");
        file(dan, "THREAD", hidden, "SPAM");
        assertThat(threadStatus(hidden)).isEqualTo("HIDDEN");
        var decided = threadId(startThread(ada, "Already decided thread " + tag));
        file(bob, "THREAD", decided, "SPAM");
        send(
                        post(QUEUE + "/THREAD/" + decided + "/decision"),
                        moderator(),
                        mapper.createObjectNode().put("decision", "HIDE"))
                .andExpect(status().isOk());
        var otherNumber = startThread(ada, "Another reported thread " + tag);
        var reply = replyId(otherNumber, reply(cat, otherNumber, "Join my channel " + tag));
        file(bob, "REPLY", reply, "SPAM");

        var result = read(send(post(DISMISS), moderator(), targets("THREAD", hidden, "THREAD", decided, "REPLY", reply))
                .andExpect(status().isOk()));

        assertThat(result.get("dismissed").asInt()).isEqualTo(2);
        assertThat(result.get("skipped").get(0).get("code").asText()).isEqualTo("REPORTS_ALREADY_DECIDED");
        // The first target's dismissal (with its restore) stays committed; the refused one changed nothing.
        assertThat(threadStatus(hidden)).isEqualTo("VISIBLE");
        assertThat(auditActions(hidden)).containsExactly("thread.hidden", "thread.restored", "report.decided");
        send(get(PUBLIC + hiddenNumber), null, null).andExpect(status().isOk());
        assertThat(threadStatus(decided)).isEqualTo("HIDDEN");
        assertThat(reportStatuses(decided)).containsExactly("UPHELD");
        assertThat(reportStatuses(reply)).containsExactly("DISMISSED");
    }

    @Test
    void dismissReportsInBulk_invalidOrForbidden_isRefused() throws Exception {
        var thread = threadId(startThread(ada, "Reported and kept open " + tag));
        file(bob, "THREAD", thread, "SPAM");

        send(post(DISMISS), moderator(), targets())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var many = new Object[102];
        for (var i = 0; i < many.length; i += 2) {
            many[i] = "THREAD";
            many[i + 1] = UUID.randomUUID();
        }
        send(post(DISMISS), moderator(), targets(many))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var noId = mapper.createObjectNode();
        noId.putArray("targets").addObject().put("targetType", "THREAD");
        send(post(DISMISS), moderator(), noId)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(DISMISS), moderator(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        send(post(DISMISS), member(bob), targets("THREAD", thread))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(post(DISMISS), authorToken(), targets("THREAD", thread)).andExpect(status().isForbidden());
        send(post(DISMISS), queueOnly(), targets("THREAD", thread)).andExpect(status().isForbidden());
        send(post(DISMISS), moderatorWithoutMfa(), targets("THREAD", thread))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        assertThat(reportStatuses(thread)).containsExactly("OPEN");
    }

    // --- GET the hidden content

    @Test
    void listHiddenContent_hideListRestore_contentVisibleToGuestsAgain() throws Exception {
        var threadNumber = startThread(ada, "Hidden thread to restore " + tag);
        var thread = threadId(threadNumber);
        var replyNumber = reply(cat, threadNumber, "A hidden reply " + tag);
        var reply = replyId(threadNumber, replyNumber);
        file(bob, "REPLY", reply, "ABUSE");
        send(post(ADMIN_THREADS + threadNumber + "/replies/" + replyNumber + "/hide"), moderator(), null)
                .andExpect(status().isOk());
        send(post(ADMIN_THREADS + threadNumber + "/hide"), moderator(), null).andExpect(status().isOk());

        var page = read(send(get(HIDDEN).param("q", tag).param("size", "100"), moderator(), null)
                .andExpect(status().isOk()));
        assertThat(ids(page, thread, reply)).containsExactly(thread.toString(), reply.toString());
        assertThat(page.get("total").asLong()).isEqualTo(2);
        var threadItem = page.get("items").get(0);
        assertThat(threadItem.get("targetType").asText()).isEqualTo("THREAD");
        assertThat(threadItem.get("number").asLong()).isEqualTo(threadNumber);
        assertThat(threadItem.get("replyNumber").isNull()).isTrue();
        assertThat(threadItem.get("snippet").asText()).isEqualTo("Hidden thread to restore " + tag);
        assertThat(threadItem.get("authorHandle").asText()).startsWith("ada");
        assertThat(threadItem.get("openReports").asLong()).isZero();
        assertThat(threadItem.get("hiddenSince").asText()).isNotBlank();
        var replyItem = page.get("items").get(1);
        assertThat(replyItem.get("targetType").asText()).isEqualTo("REPLY");
        assertThat(replyItem.get("number").asLong()).isEqualTo(threadNumber);
        assertThat(replyItem.get("replyNumber").asInt()).isEqualTo(replyNumber);
        assertThat(replyItem.get("snippet").asText()).isEqualTo("A hidden reply " + tag);
        assertThat(replyItem.get("authorHandle").asText()).startsWith("cat");
        assertThat(replyItem.get("openReports").asLong()).isEqualTo(1);
        var replies = read(send(get(HIDDEN).param("q", tag).param("targetType", "REPLY"), moderator(), null)
                .andExpect(status().isOk()));
        assertThat(ids(replies, thread, reply)).containsExactly(reply.toString());

        send(post(ADMIN_THREADS + threadNumber + "/restore"), moderator(), null).andExpect(status().isOk());
        send(post(ADMIN_THREADS + threadNumber + "/replies/" + replyNumber + "/restore"), moderator(), null)
                .andExpect(status().isOk());

        var after = read(send(get(HIDDEN).param("q", tag), moderator(), null).andExpect(status().isOk()));
        assertThat(ids(after, thread, reply)).isEmpty();
        send(get(PUBLIC + threadNumber), null, null).andExpect(status().isOk());
        var visible =
                read(send(get(PUBLIC + threadNumber + "/replies"), null, null).andExpect(status().isOk()));
        assertThat(visible.get("items").get(0).get("id").asText()).isEqualTo(reply.toString());
        assertThat(auditActions(thread)).contains("thread.hidden", "thread.restored");
        assertThat(auditActions(reply)).contains("reply.hidden", "reply.restored");
    }

    @Test
    void listHiddenContent_pendingOrDeleted_isNotListed_searchEscapesWildcards() throws Exception {
        var shownNumber = startThread(ada, "Shown hidden thread " + tag);
        var shown = threadId(shownNumber);
        send(post(ADMIN_THREADS + shownNumber + "/hide"), moderator(), null).andExpect(status().isOk());
        var deletedNumber = startThread(ada, "Deleted hidden thread " + tag);
        var deleted = threadId(deletedNumber);
        send(post(ADMIN_THREADS + deletedNumber + "/hide"), moderator(), null).andExpect(status().isOk());
        jdbc.update("UPDATE forum.threads SET deleted_at = ? WHERE id = ?", Timestamp.from(clock.instant()), deleted);
        var pending = threadId(startThread(ada, "Pending thread " + tag));
        jdbc.update("UPDATE forum.threads SET status = 'PENDING_APPROVAL' WHERE id = ?", pending);

        var page = read(send(get(HIDDEN).param("q", tag), moderator(), null).andExpect(status().isOk()));
        assertThat(ids(page, shown, deleted, pending)).containsExactly(shown.toString());

        var byBody = read(send(get(HIDDEN).param("q", "question about SIZING " + tag), moderator(), null)
                .andExpect(status().isOk()));
        assertThat(ids(byBody, shown)).containsExactly(shown.toString());
        var wildcard =
                read(send(get(HIDDEN).param("q", "%" + tag), moderator(), null).andExpect(status().isOk()));
        assertThat(ids(wildcard, shown)).isEmpty();
        var underscore = read(
                send(get(HIDDEN).param("q", "Shown_hidden"), moderator(), null).andExpect(status().isOk()));
        assertThat(ids(underscore, shown)).isEmpty();
    }

    @Test
    void listHiddenContent_invalidOrForbidden_isRefused() throws Exception {
        send(get(HIDDEN).param("q", "x".repeat(101)), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(HIDDEN).param("targetType", "MEMBER"), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(HIDDEN).param("size", "0"), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(HIDDEN).param("page", "-1"), moderator(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(HIDDEN).param("q", "x".repeat(100)), moderator(), null).andExpect(status().isOk());

        send(get(HIDDEN), member(bob), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get(HIDDEN), authorToken(), null).andExpect(status().isForbidden());
        send(get(HIDDEN), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(get(HIDDEN), null, null).andExpect(status().isUnauthorized());
    }
}
