package com.edgefromzero.forum.reply;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.reply.application.ReplyStore;
import com.edgefromzero.forum.thread.infrastructure.ForumAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * FRM-04 against PostgreSQL (skipped without Docker): the four endpoints with their cases, numbers and the reply count
 * under concurrency, the lock, sanitizing with Quote blocks, the edit window and its audit entry, soft deletion with the
 * accepted answer, {@code forum.reply.created} in the outbox, the exporter and the account-deletion subscriber.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RepliesIT extends PostgresTestBase {

    private static final String BODY = "<p>I risk <strong>1 %</strong> per trade.</p>";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private ForumDataExporter exporter;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private String bobHandle;
    private String tag;
    private UUID category;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        bobHandle = jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, bob);
        category = category("c-" + tag);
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

    private void mute(UUID user) {
        var now = clock.instant();
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE', 'Spam', ?, 'it')",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                user,
                Timestamp.from(now.plus(Duration.ofDays(1))));
    }

    private String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    private String unverified(UUID id) {
        return "Bearer " + tokens.of(id, false, false, Role.MEMBER);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private static String member(long threadNumber) {
        return "/api/v1/forum/threads/" + threadNumber + "/replies";
    }

    private static String publicList(long threadNumber) {
        return "/api/v1/public/forum/threads/" + threadNumber + "/replies";
    }

    private ObjectNode replyBody(String bodyHtml, Integer replyTo) {
        var body = mapper.createObjectNode().put("bodyHtml", bodyHtml);
        if (replyTo != null) {
            body.put("replyToNumber", replyTo);
        }
        return body;
    }

    private ObjectNode editBody(String bodyHtml, long version) {
        return mapper.createObjectNode().put("bodyHtml", bodyHtml).put("version", version);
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

    private int reply(UUID author, Integer replyTo) throws Exception {
        return read(send(post(member(thread)), member(author), replyBody(BODY, replyTo))
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
    }

    private UUID threadId() {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, thread);
    }

    private UUID replyId(int number) {
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?", UUID.class, threadId(), number);
    }

    private int replyCount() {
        return jdbc.queryForObject("SELECT reply_count FROM forum.threads WHERE number = ?", Integer.class, thread);
    }

    // --- POST /api/v1/forum/threads/{number}/replies

    @Test
    void postReply_toTheThreadAndToAReply_isCreatedCountedAndPublished() throws Exception {
        send(post(member(thread)), member(bob), replyBody(BODY, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.replyToNumber").isEmpty())
                .andExpect(jsonPath("$.author.id").value(bob.toString()))
                .andExpect(jsonPath("$.bodyHtml").value(BODY))
                .andExpect(jsonPath("$.deleted").value(false))
                .andExpect(jsonPath("$.version").value(0));
        send(post(member(thread)), member(ada), replyBody(BODY, 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value(2))
                .andExpect(jsonPath("$.replyToNumber").value(1));

        assertThat(replyCount()).isEqualTo(2);
        var row = jdbc.queryForMap(
                "SELECT r.created_at, t.last_reply_at, r.reply_to_id FROM forum.replies r"
                        + " JOIN forum.threads t ON t.id = r.thread_id WHERE r.thread_id = ? AND r.number = 2",
                threadId());
        assertThat(row.get("last_reply_at")).isEqualTo(row.get("created_at"));
        assertThat(row.get("reply_to_id")).isEqualTo(replyId(1));
        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(jsonPath("$.replyCount").value(2))
                .andExpect(jsonPath("$.version").value(0));

        var payloads = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                        + " AND payload ->> 'threadId' = ? ORDER BY payload ->> 'number'",
                String.class,
                threadId().toString());
        assertThat(payloads).hasSize(2);
        var event = mapper.readTree(payloads.get(0));
        assertThat(event.get("replyId").asText()).isEqualTo(replyId(1).toString());
        assertThat(event.get("number").asInt()).isEqualTo(1);
        assertThat(event.get("authorId").asText()).isEqualTo(bob.toString());
        assertThat(event.get("recipientIds").isArray()).isTrue();
        // The Thread's author is Watching through Auto-watch (FRM-10); SubscriptionsIT covers the other watchers.
        assertThat(event.get("recipientIds")).hasSize(1);
        assertThat(event.get("recipientIds").get(0).asText()).isEqualTo(ada.toString());
        assertThat(jdbc.queryForObject(
                        "SELECT event_version FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                                + " AND payload ->> 'replyId' = ?",
                        Integer.class,
                        replyId(1).toString()))
                .isEqualTo(1);
    }

    @Test
    void postReply_newReply_movesTheThreadToTheTopOfTheList() throws Exception {
        var newer = startThread(bob, "A newer thread here " + tag);

        reply(bob, null);

        send(get("/api/v1/public/forum/threads").param("category", "c-" + tag), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].number").value(thread))
                .andExpect(jsonPath("$.items[0].replyCount").value(1))
                .andExpect(jsonPath("$.items[1].number").value(newer));
    }

    @Test
    void postReply_xssAndQuote_isStoredSafeWithTheQuoteKept() throws Exception {
        var quote = "<blockquote data-quote=\"" + bobHandle + "\" data-quote-link=\"/forum/t/" + thread
                + "/x#reply-1\"><p>quoted</p></blockquote>";
        var number = read(send(
                                post(member(thread)),
                                member(ada),
                                replyBody(
                                        quote + "<p onclick=\"x()\">Hi <a href=\"javascript:alert(1)\">x</a>"
                                                + " <a href=\"https://example.com\">ok</a></p><script>alert(1)</script>",
                                        null))
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();

        var row = jdbc.queryForMap(
                "SELECT body_html, body_text FROM forum.replies WHERE thread_id = ? AND number = ?",
                threadId(),
                number);
        assertThat((String) row.get("body_html"))
                .startsWith(quote)
                .doesNotContain("<script")
                .doesNotContain("onclick")
                .doesNotContain("javascript:")
                .contains("rel=\"noopener noreferrer nofollow ugc\"");
        assertThat(row.get("body_text")).isEqualTo("quoted Hi x ok");
    }

    @Test
    void postReply_invalidBody_isValidationFailed() throws Exception {
        send(post(member(thread)), member(bob), replyBody("<p> </p>", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(member(thread)), member(bob), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(member(thread)), member(bob), replyBody(BODY, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(member(thread)), member(bob), replyBody("<p>" + "a".repeat(50_001) + "</p>", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var longQuote = "<blockquote data-quote=\"ada_1\" data-quote-link=\"/forum/t/1/x\">" + "a".repeat(1_001)
                + "</blockquote><p>mine</p>";
        send(post(member(thread)), member(bob), replyBody(longQuote, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(replyCount()).isZero();
    }

    @Test
    void postReply_guestUnverifiedOrMuted_isRefused() throws Exception {
        send(post(member(thread)), null, replyBody(BODY, null)).andExpect(status().isUnauthorized());
        send(post(member(thread)), unverified(bob), replyBody(BODY, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mute(bob);
        send(post(member(thread)), member(bob), replyBody(BODY, null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.replies WHERE thread_id = ?", Long.class, threadId()))
                .isZero();
    }

    @Test
    void postReply_unknownOrHiddenThread_orUnknownDeletedForeignTarget_isNotFound() throws Exception {
        send(post(member(999_999_999L)), member(bob), replyBody(BODY, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        reply(bob, null);
        reply(bob, null);
        send(delete(member(thread) + "/2"), member(bob), null).andExpect(status().isNoContent());
        var other = startThread(bob, "Another thread here " + tag);
        for (int i = 0; i < 3; i++) {
            send(post(member(other)), member(bob), replyBody(BODY, null)).andExpect(status().isCreated());
        }

        for (var target : List.of(9, 2, 3)) {
            send(post(member(thread)), member(ada), replyBody(BODY, target))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        }
        jdbc.update("UPDATE forum.replies SET status = 'HIDDEN' WHERE thread_id = ? AND number = 1", threadId());
        send(post(member(thread)), member(ada), replyBody(BODY, 1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        send(post(member(thread)), member(ada), replyBody(BODY, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void postReply_lockedThread_isConflictForMembersButNotModerators() throws Exception {
        jdbc.update("UPDATE forum.threads SET locked = TRUE WHERE number = ?", thread);

        send(post(member(thread)), member(bob), replyBody(BODY, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("THREAD_LOCKED"));
        send(post(member(thread)), moderator(), replyBody(BODY, null)).andExpect(status().isCreated());
    }

    @Test
    void postReply_twentyAtOnce_getNumbersOneToTwentyAndTheCount() throws Exception {
        int writers = 20;
        var pool = Executors.newFixedThreadPool(writers);
        var ready = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Integer>>();
            for (int i = 0; i < writers; i++) {
                var author = i % 2 == 0 ? ada : bob;
                futures.add(pool.submit(() -> {
                    ready.await();
                    return reply(author, null);
                }));
            }
            ready.countDown();
            var numbers = new HashSet<Integer>();
            for (var future : futures) {
                numbers.add(future.get());
            }
            assertThat(numbers).hasSize(writers).allMatch(n -> n >= 1 && n <= writers);
        } finally {
            pool.shutdownNow();
        }
        assertThat(replyCount()).isEqualTo(writers);
    }

    // --- GET /api/v1/public/forum/threads/{number}/replies

    @Test
    void listReplies_byNumber_twentyToAPage_hiddenLeftOutDeletedAsPlaceholders() throws Exception {
        for (int i = 0; i < 22; i++) {
            reply(i % 2 == 0 ? bob : ada, i == 1 ? 1 : null);
        }
        jdbc.update("UPDATE forum.replies SET status = 'HIDDEN' WHERE thread_id = ? AND number = 3", threadId());
        send(delete(member(thread) + "/1"), member(bob), null).andExpect(status().isNoContent());

        send(get(publicList(thread)), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(21))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].number").value(1))
                .andExpect(jsonPath("$.items[0].deleted").value(true))
                .andExpect(jsonPath("$.items[0].bodyHtml").isEmpty())
                .andExpect(jsonPath("$.items[0].author").isEmpty())
                .andExpect(jsonPath("$.items[1].number").value(2))
                .andExpect(jsonPath("$.items[1].replyToNumber").value(1))
                .andExpect(jsonPath("$.items[1].author.id").value(ada.toString()))
                .andExpect(jsonPath("$.items[2].number").value(4));
        send(get(publicList(thread)).param("page", "1"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(22));
        assertThat(replyCount()).isEqualTo(20);
    }

    @Test
    void listReplies_badPaging_isValidationFailed_unknownOrHiddenThreadNotFound() throws Exception {
        send(get(publicList(thread)).param("size", "51"), null, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(publicList(999_999_999L)), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        send(get(publicList(thread)), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    // --- PUT /api/v1/forum/threads/{number}/replies/{replyNumber}

    @Test
    void editReply_authorInWindow_isEdited_noMarkerWithinFiveMinutes() throws Exception {
        reply(bob, null);

        send(put(member(thread) + "/1"), member(bob), editBody("<p>Now 2 %</p>", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bodyHtml").value("<p>Now 2 %</p>"))
                .andExpect(jsonPath("$.editedAt").isEmpty())
                .andExpect(jsonPath("$.version").value(1));
        assertThat(jdbc.queryForObject("SELECT body_text FROM forum.replies WHERE id = ?", String.class, replyId(1)))
                .isEqualTo("Now 2 %");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                                + " AND payload ->> 'replyId' = ?",
                        Integer.class,
                        replyId(1).toString()))
                .isEqualTo(1);
    }

    @Test
    void editReply_invalidFields_isValidationFailed() throws Exception {
        reply(bob, null);

        send(put(member(thread) + "/1"), member(bob), editBody("<p> </p>", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(member(thread) + "/1"), member(bob), mapper.createObjectNode().put("bodyHtml", BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void editReply_anotherMemberDeletedOrUnknown_isReplyNotFound() throws Exception {
        reply(bob, null);
        reply(bob, null);
        send(delete(member(thread) + "/2"), member(bob), null).andExpect(status().isNoContent());

        for (var path : List.of("/1", "/2", "/9")) {
            var token = "/1".equals(path) ? member(ada) : member(bob);
            send(put(member(thread) + path), token, editBody(BODY, 0))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        }
    }

    @Test
    void editReply_afterTheWindow_isClosedForTheAuthor_moderatorEditsWithAudit() throws Exception {
        reply(bob, null);
        var created = clock.instant().minus(Duration.ofHours(24)).minusSeconds(5);
        jdbc.update("UPDATE forum.replies SET created_at = ? WHERE id = ?", Timestamp.from(created), replyId(1));

        send(put(member(thread) + "/1"), member(bob), editBody("<p>late</p>", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EDIT_WINDOW_CLOSED"));
        send(put(member(thread) + "/1"), moderator(), editBody("<p>Moderated text</p>", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author.id").value(bob.toString()));

        var audit = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'action' = 'reply.edited' AND payload ->> 'actorId' = ?",
                String.class,
                moderator.toString());
        assertThat(audit).hasSize(1);
        var payload = mapper.readTree(audit.get(0));
        assertThat(payload.get("targetType").asText()).isEqualTo("reply");
        assertThat(payload.get("targetId").asText()).isEqualTo(replyId(1).toString());
        assertThat(payload.get("after").get("threadNumber").asLong()).isEqualTo(thread);
        assertThat(payload.get("after").get("replyNumber").asInt()).isEqualTo(1);
        assertThat(audit.get(0)).doesNotContain("Moderated text");
    }

    @Test
    void editReply_staleVersion_isConflict_andMutedAuthorIsRefused() throws Exception {
        reply(bob, null);
        send(put(member(thread) + "/1"), member(bob), editBody("<p>one</p>", 0)).andExpect(status().isOk());

        send(put(member(thread) + "/1"), member(bob), editBody("<p>two</p>", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        mute(bob);
        send(put(member(thread) + "/1"), member(bob), editBody("<p>two</p>", 1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
    }

    // --- DELETE /api/v1/forum/threads/{number}/replies/{replyNumber}

    @Test
    void deleteOwnReply_author_isSoftWithCountAndAcceptedAnswerCleared() throws Exception {
        reply(bob, null);
        reply(ada, 1);
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE number = ?", replyId(1), thread);

        send(delete(member(thread) + "/1"), member(bob), null).andExpect(status().isNoContent());

        var row = jdbc.queryForMap(
                "SELECT deleted_at, body_html, body_text, number FROM forum.replies WHERE id = ?", replyId(1));
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("body_html")).isEqualTo("");
        assertThat(row.get("body_text")).isEqualTo("");
        assertThat(replyCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT accepted_reply_id FROM forum.threads WHERE number = ?", UUID.class, thread))
                .isNull();
        assertThat(reply(ada, null)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                                + " AND payload ->> 'threadId' = ?",
                        Integer.class,
                        threadId().toString()))
                .isEqualTo(3);
    }

    @Test
    void deleteOwnReply_anotherMemberModeratorTwiceOrUnknown_isReplyNotFound() throws Exception {
        reply(bob, null);

        send(delete(member(thread) + "/1"), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(delete(member(thread) + "/1"), moderator(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(delete(member(thread) + "/1"), member(bob), null).andExpect(status().isNoContent());
        send(delete(member(thread) + "/1"), member(bob), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(delete(member(thread) + "/1"), null, null).andExpect(status().isUnauthorized());
        assertThat(replyCount()).isZero();
    }

    // --- the exporter and forum.account-deletion

    @Test
    void exporter_listsTheMembersRepliesNotDeleted() throws Exception {
        reply(bob, null);
        reply(bob, null);
        reply(ada, null);
        send(delete(member(thread) + "/2"), member(bob), null).andExpect(status().isNoContent());

        var data = (Map<?, ?>) exporter.export(bob).data();

        @SuppressWarnings("unchecked")
        var replies = (List<ReplyStore.ExportedReply>) data.get("replies");
        assertThat(replies).hasSize(1);
        assertThat(replies.get(0).threadNumber()).isEqualTo(thread);
        assertThat(replies.get(0).replyNumber()).isEqualTo(1);
        assertThat(replies.get(0).bodyText()).isEqualTo("I risk 1 % per trade.");
    }

    @Test
    void accountDeletion_keepsTheReplies_once() throws Exception {
        reply(bob, null);
        var payload = mapper.createObjectNode().put("userId", bob.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject("SELECT author_id FROM forum.replies WHERE id = ?", UUID.class, replyId(1)))
                .isEqualTo(bob);
        assertThat(replyCount()).isEqualTo(1);
    }
}
