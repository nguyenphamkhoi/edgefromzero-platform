package com.edgefromzero.forum.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.forum.facade.ThreadDirectory;
import com.edgefromzero.forum.moderation.application.ForumModeration;
import com.edgefromzero.forum.moderation.application.ModerationActor;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FRM-08 against PostgreSQL (skipped without Docker): the seven endpoints with their cases, a Member and a staff token
 * without {@code mfa} refused, pinned ordering, the lock against a Member's reply, hidden content absent from every
 * public read and present, flagged, for a Moderator, the reply count and the accepted answer, the system lock, and one
 * {@code forum.audit.recorded} entry per action.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ModerationIT extends PostgresTestBase {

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
    private ThreadDirectory directory;

    @Autowired
    private ForumModeration moderation;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private String moderatorHandle;
    private String tag;
    private UUID category;
    private UUID otherCategory;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        moderatorHandle =
                jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, moderator);
        category = category("c-" + tag);
        otherCategory = category("o-" + tag);
        thread = startThread(ada, "How much do you risk " + tag);
    }

    // --- fixtures

    private UUID account(String prefix, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + prefix,
                now);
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

    private long startThread(UUID author, String title) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", "<p>A question</p>");
        return read(send(post("/api/v1/forum/threads"), member(author), body).andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private int reply(UUID author, long threadNumber) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>I risk 1 %.</p>");
        return read(send(post("/api/v1/forum/threads/" + threadNumber + "/replies"), member(author), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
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

    private static String admin(long number) {
        return "/api/v1/admin/forum/threads/" + number;
    }

    private static String adminReply(long number, int replyNumber) {
        return admin(number) + "/replies/" + replyNumber;
    }

    private JsonNode pin(String scope) {
        return mapper.createObjectNode().put("scope", scope);
    }

    private JsonNode reason(String reason) {
        return mapper.createObjectNode().put("reason", reason);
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

    private UUID threadId(long number) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, number);
    }

    private UUID replyId(long number, int replyNumber) {
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?",
                UUID.class,
                threadId(number),
                replyNumber);
    }

    private List<JsonNode> audit(UUID targetId) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'targetId' = ? ORDER BY payload ->> 'occurredAt', id",
                String.class,
                targetId.toString());
        var entries = new java.util.ArrayList<JsonNode>();
        for (var row : rows) {
            entries.add(mapper.readTree(row));
        }
        return entries;
    }

    private long categoryCount(String slug) throws Exception {
        for (var node : read(send(get("/api/v1/public/forum/categories"), null, null))) {
            if (slug.equals(node.get("slug").asText())) {
                return node.get("threadCount").asLong();
            }
        }
        throw new AssertionError("category " + slug + " not listed");
    }

    // --- PUT /pin

    @Test
    void setThreadPin_categoryAndGlobal_orderTheLatestListsAndAreAudited() throws Exception {
        var second = startThread(bob, "A second thread here " + tag);
        var third = startThread(bob, "A third thread here " + tag);

        send(put(admin(thread) + "/pin"), moderator(), pin("CATEGORY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(thread))
                .andExpect(jsonPath("$.pinned").value("CATEGORY"))
                .andExpect(jsonPath("$.hidden").value(false));
        send(put(admin(second) + "/pin"), moderator(), pin("GLOBAL")).andExpect(status().isOk());

        send(get(PUBLIC).param("category", "c-" + tag), null, null)
                .andExpect(jsonPath("$.items[0].number").value(second))
                .andExpect(jsonPath("$.items[0].pinned").value("GLOBAL"))
                .andExpect(jsonPath("$.items[1].number").value(thread))
                .andExpect(jsonPath("$.items[2].number").value(third));
        var all = read(send(get(PUBLIC).param("size", "50"), null, null));
        assertThat(all.get("items").get(0).get("number").asLong()).isEqualTo(second);
        send(get(PUBLIC).param("category", "c-" + tag).param("sort", "unanswered"), null, null)
                .andExpect(jsonPath("$.items[0].number").value(third));

        var entries = audit(threadId(thread));
        assertThat(entries).hasSize(1);
        var entry = entries.get(0);
        assertThat(entry.get("action").asText()).isEqualTo("thread.pinned");
        assertThat(entry.get("actorId").asText()).isEqualTo(moderator.toString());
        assertThat(entry.get("actorLabel").asText()).isEqualTo(moderatorHandle);
        assertThat(entry.get("targetType").asText()).isEqualTo("thread");
        assertThat(entry.get("before").get("pinned").asText()).isEqualTo("NONE");
        assertThat(entry.get("after").get("pinned").asText()).isEqualTo("CATEGORY");

        send(put(admin(thread) + "/pin"), moderator(), pin("NONE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinned").value("NONE"));
        assertThat(audit(threadId(thread)).get(1).get("action").asText()).isEqualTo("thread.unpinned");
    }

    @Test
    void setThreadPin_invalidScope_isValidationFailed() throws Exception {
        send(put(admin(thread) + "/pin"), moderator(), pin("TOP"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        send(put(admin(thread) + "/pin"), moderator(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void setThreadPin_memberOrStaffWithoutMfa_isForbidden() throws Exception {
        send(put(admin(thread) + "/pin"), member(ada), pin("GLOBAL"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(put(admin(thread) + "/pin"), moderatorWithoutMfa(), pin("GLOBAL"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(put(admin(thread) + "/pin"), null, pin("GLOBAL")).andExpect(status().isUnauthorized());
        assertThat(audit(threadId(thread))).isEmpty();
    }

    @Test
    void setThreadPin_unknownThread_isThreadNotFound() throws Exception {
        send(put(admin(999_999_999) + "/pin"), moderator(), pin("GLOBAL"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void setThreadPin_samePin_changesNothingAndAuditsNothing() throws Exception {
        send(put(admin(thread) + "/pin"), moderator(), pin("NONE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinned").value("NONE"));
        assertThat(audit(threadId(thread))).isEmpty();
    }

    // --- PUT /lock

    @Test
    void setThreadLock_locked_refusesMembersRepliesButNotModerators_andUnlocks() throws Exception {
        send(
                        put(admin(thread) + "/lock"),
                        moderator(),
                        mapper.createObjectNode().put("locked", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(true));

        var body = mapper.createObjectNode().put("bodyHtml", "<p>Still here</p>");
        send(post("/api/v1/forum/threads/" + thread + "/replies"), member(bob), body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("THREAD_LOCKED"));
        send(post("/api/v1/forum/threads/" + thread + "/replies"), moderator(), body)
                .andExpect(status().isCreated());
        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(true));

        send(
                        put(admin(thread) + "/lock"),
                        moderator(),
                        mapper.createObjectNode().put("locked", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(false));
        reply(bob, thread);

        var entries = audit(threadId(thread));
        assertThat(entries)
                .extracting(e -> e.get("action").asText())
                .containsExactly("thread.locked", "thread.unlocked");
        assertThat(entries.get(0).get("before").get("locked").asBoolean()).isFalse();
        assertThat(entries.get(0).get("after").get("locked").asBoolean()).isTrue();
    }

    @Test
    void setThreadLock_cases_validationForbiddenNotFound() throws Exception {
        send(put(admin(thread) + "/lock"), moderator(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(
                        put(admin(thread) + "/lock"),
                        member(ada),
                        mapper.createObjectNode().put("locked", true))
                .andExpect(status().isForbidden());
        send(
                        put(admin(999_999_999) + "/lock"),
                        moderator(),
                        mapper.createObjectNode().put("locked", true))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void lock_systemActor_locksAndUnlocksWithAuditActorSystem() throws Exception {
        var id = threadId(thread);

        transactions.executeWithoutResult(status -> moderation.lock(id, true, ModerationActor.system()));

        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(jsonPath("$.locked").value(true));
        var entry = audit(id).get(0);
        assertThat(entry.get("action").asText()).isEqualTo("thread.locked");
        assertThat(entry.get("actorId").isNull()).isTrue();
        assertThat(entry.get("actorLabel").asText()).isEqualTo("system");
        assertThat(jdbc.queryForObject("SELECT updated_by FROM forum.threads WHERE id = ?", String.class, id))
                .isEqualTo("system");

        send(
                        put(admin(thread) + "/lock"),
                        moderator(),
                        mapper.createObjectNode().put("locked", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locked").value(false));
    }

    // --- PUT /category

    @Test
    void moveThread_otherCategory_movesCountsAndAudits() throws Exception {
        var before = categoryCount("c-" + tag);

        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", otherCategory.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category.id").value(otherCategory.toString()))
                .andExpect(jsonPath("$.category.slug").value("o-" + tag));

        assertThat(categoryCount("c-" + tag)).isEqualTo(before - 1);
        assertThat(categoryCount("o-" + tag)).isEqualTo(1);
        var entry = audit(threadId(thread)).get(0);
        assertThat(entry.get("action").asText()).isEqualTo("thread.moved");
        assertThat(entry.get("before").get("categoryId").asText()).isEqualTo(category.toString());
        assertThat(entry.get("after").get("categoryId").asText()).isEqualTo(otherCategory.toString());
    }

    @Test
    void moveThread_conflicts_sameCategorySystemCategoryAndDiscussion() throws Exception {
        var blog = jdbc.queryForObject(
                "SELECT id FROM forum.categories WHERE system_key = 'BLOG_DISCUSSIONS'", UUID.class);
        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", category.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SAME_CATEGORY"));
        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", blog.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYSTEM_CATEGORY_PROTECTED"));

        jdbc.update(
                "UPDATE forum.threads SET category_id = ?, post_id = ? WHERE number = ?",
                blog,
                UUID.randomUUID(),
                thread);
        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", otherCategory.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SYSTEM_CATEGORY_PROTECTED"));
        assertThat(audit(threadId(thread))).isEmpty();
    }

    @Test
    void moveThread_cases_validationForbiddenNotFound() throws Exception {
        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        send(put(admin(thread) + "/category"), moderator(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(
                        put(admin(thread) + "/category"),
                        member(ada),
                        mapper.createObjectNode().put("categoryId", otherCategory.toString()))
                .andExpect(status().isForbidden());
        send(
                        put(admin(999_999_999) + "/category"),
                        moderator(),
                        mapper.createObjectNode().put("categoryId", otherCategory.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(
                        put(admin(thread) + "/category"),
                        moderator(),
                        mapper.createObjectNode()
                                .put("categoryId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    // --- POST /hide and /restore of a Thread

    @Test
    void hideThread_leavesEveryPublicRead_moderatorSeesItFlagged_restoreBringsItBack() throws Exception {
        reply(bob, thread);
        var countBefore = categoryCount("c-" + tag);

        send(post(admin(thread) + "/hide"), moderator(), reason("Spam link farm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(true))
                .andExpect(jsonPath("$.reason").doesNotExist());

        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(get(PUBLIC + "/" + thread), member(ada), null).andExpect(status().isNotFound());
        send(get(PUBLIC + "/" + thread + "/replies"), member(bob), null).andExpect(status().isNotFound());
        send(post(PUBLIC + "/" + thread + "/views"), null, null).andExpect(status().isNotFound());
        var listed = read(send(get(PUBLIC).param("category", "c-" + tag), null, null));
        assertThat(listed.get("total").asLong()).isZero();
        assertThat(categoryCount("c-" + tag)).isEqualTo(countBefore - 1);
        assertThat(directory.byNumber(thread)).isEmpty();
        send(
                        post("/api/v1/forum/threads/" + thread + "/replies"),
                        member(bob),
                        mapper.createObjectNode().put("bodyHtml", "<p>x y</p>"))
                .andExpect(status().isNotFound());

        send(get(PUBLIC + "/" + thread), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(true));
        send(get(PUBLIC + "/" + thread + "/replies"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
        assertThat(read(send(get(PUBLIC).param("category", "c-" + tag), moderator(), null))
                        .get("total")
                        .asLong())
                .isZero();

        send(post(admin(thread) + "/restore"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(false));
        send(get(PUBLIC + "/" + thread), null, null).andExpect(status().isOk());
        assertThat(directory.byNumber(thread)).isPresent();

        var entries = audit(threadId(thread));
        assertThat(entries)
                .extracting(e -> e.get("action").asText())
                .containsExactly("thread.hidden", "thread.restored");
        assertThat(entries.get(0).get("before").get("status").asText()).isEqualTo("VISIBLE");
        assertThat(entries.get(0).get("after").get("status").asText()).isEqualTo("HIDDEN");
        assertThat(entries.get(0).get("after").get("reason").asText()).isEqualTo("Spam link farm");
        assertThat(entries.get(1).get("after").get("status").asText()).isEqualTo("VISIBLE");
    }

    @Test
    void hideThread_cases_validationForbiddenNotFoundConflict() throws Exception {
        send(post(admin(thread) + "/hide"), moderator(), reason("ab"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(admin(thread) + "/hide"), member(ada), null).andExpect(status().isForbidden());
        send(post(admin(thread) + "/hide"), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post(admin(999_999_999) + "/hide"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));

        send(post(admin(thread) + "/hide"), moderator(), null).andExpect(status().isOk());
        send(post(admin(thread) + "/hide"), moderator(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_HIDDEN"));
        assertThat(audit(threadId(thread))).hasSize(1);
        assertThat(audit(threadId(thread)).get(0).get("after").has("reason")).isFalse();
    }

    @Test
    void restoreThread_cases_forbiddenNotFoundConflict() throws Exception {
        send(post(admin(thread) + "/restore"), moderator(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_HIDDEN"));
        send(post(admin(thread) + "/restore"), member(ada), null).andExpect(status().isForbidden());
        send(post(admin(999_999_999) + "/restore"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    // --- POST /replies/{replyNumber}/hide and /restore

    @Test
    void hideReply_leavesTheListAndCount_moderatorSeesItFlagged_acceptedAnswerCleared() throws Exception {
        reply(bob, thread);
        reply(ada, thread);
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE number = ?", replyId(thread, 1), thread);

        send(post(adminReply(thread, 1) + "/hide"), moderator(), reason("Personal attack"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.hidden").value(true));

        send(get(PUBLIC + "/" + thread + "/replies"), null, null)
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].number").value(2))
                .andExpect(jsonPath("$.items[0].hidden").value(false));
        send(get(PUBLIC + "/" + thread + "/replies"), member(ada), null)
                .andExpect(jsonPath("$.total").value(1));
        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(jsonPath("$.replyCount").value(1))
                .andExpect(jsonPath("$.solved").value(false));
        send(get(PUBLIC + "/" + thread + "/replies"), moderator(), null)
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].number").value(1))
                .andExpect(jsonPath("$.items[0].hidden").value(true));
        assertThat(jdbc.queryForObject(
                        "SELECT accepted_reply_id FROM forum.threads WHERE number = ?", UUID.class, thread))
                .isNull();
        var replyTo =
                mapper.createObjectNode().put("bodyHtml", "<p>Answering</p>").put("replyToNumber", 1);
        send(post("/api/v1/forum/threads/" + thread + "/replies"), member(ada), replyTo)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));

        send(post(adminReply(thread, 1) + "/restore"), moderator(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hidden").value(false));
        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(jsonPath("$.replyCount").value(2))
                .andExpect(jsonPath("$.solved").value(false));

        var entries = audit(replyId(thread, 1));
        assertThat(entries).extracting(e -> e.get("action").asText()).containsExactly("reply.hidden", "reply.restored");
        assertThat(entries.get(0).get("targetType").asText()).isEqualTo("reply");
        assertThat(entries.get(0).get("after").get("reason").asText()).isEqualTo("Personal attack");
        assertThat(entries.get(1).get("before").get("status").asText()).isEqualTo("HIDDEN");
    }

    @Test
    void hideReply_cases_validationForbiddenNotFoundConflict() throws Exception {
        reply(bob, thread);
        send(post(adminReply(thread, 1) + "/hide"), moderator(), reason("x".repeat(301)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(adminReply(thread, 1) + "/hide"), member(ada), null).andExpect(status().isForbidden());
        send(post(adminReply(thread, 1) + "/hide"), moderatorWithoutMfa(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post(adminReply(thread, 9) + "/hide"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));

        send(post(adminReply(thread, 1) + "/hide"), moderator(), null).andExpect(status().isOk());
        send(post(adminReply(thread, 1) + "/hide"), moderator(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_HIDDEN"));
    }

    @Test
    void restoreReply_cases_forbiddenNotFoundConflict() throws Exception {
        reply(bob, thread);
        send(post(adminReply(thread, 1) + "/restore"), moderator(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_HIDDEN"));
        send(post(adminReply(thread, 1) + "/restore"), member(ada), null).andExpect(status().isForbidden());
        send(post(adminReply(thread, 9) + "/restore"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
    }
}
