package com.edgefromzero.forum.thread;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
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
 * FRM-07 against PostgreSQL (skipped without Docker): accepting, changing and clearing the Accepted answer with the five
 * cases of both endpoints, the thread view and the lists, {@code forum.answer.accepted} in the outbox and its
 * notification (once per event), the audit entry, the deletion of the accepted Reply, {@code qa_mode} turned off later,
 * the foreign key, and concurrent accepts.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class AcceptedAnswersIT extends PostgresTestBase {

    private static final String NOTIFY = "notification.answer-accepted";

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
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID moderator;
    private UUID questions;
    private UUID talk;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        var tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER);
        bob = account("bob", Role.MEMBER);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        questions = category("q-" + tag, true);
        talk = category("t-" + tag, false);
        thread = startThread(ada, questions, "Where do I put my stop " + tag);
        reply(bob, thread);
        reply(ada, thread);
        reply(moderator, thread);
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

    private UUID category(String slug, boolean qaMode) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 0,"
                        + " '#aabbcc', 'EVERYONE', ?)",
                id,
                now,
                now,
                slug,
                "Cat " + slug,
                qaMode);
        return id;
    }

    private long startThread(UUID author, UUID category, String title) throws Exception {
        var body = mapper.createObjectNode()
                .put("categoryId", category.toString())
                .put("title", title)
                .put("bodyHtml", "<p>A question</p>");
        return read(send(post("/api/v1/forum/threads"), member(author), body).andExpect(status().isCreated()))
                .get("number")
                .asLong();
    }

    private int reply(UUID author, long threadNumber) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>Below the swing low.</p>");
        return read(send(post("/api/v1/forum/threads/" + threadNumber + "/replies"), member(author), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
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

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private static String path(long threadNumber) {
        return "/api/v1/forum/threads/" + threadNumber + "/accepted-answer";
    }

    private JsonNode accept(int replyNumber) {
        return mapper.createObjectNode().put("replyNumber", replyNumber);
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

    private UUID replyId(long threadNumber, int number) {
        return jdbc.queryForObject(
                "SELECT id FROM forum.replies WHERE thread_id = ? AND number = ?",
                UUID.class,
                threadId(threadNumber),
                number);
    }

    private UUID acceptedReply(long threadNumber) {
        return jdbc.queryForObject(
                "SELECT accepted_reply_id FROM forum.threads WHERE number = ?", UUID.class, threadNumber);
    }

    private List<String> acceptedEvents(long threadNumber) {
        return jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.answer.accepted'"
                        + " AND payload ->> 'threadId' = ? ORDER BY created_at, id",
                String.class,
                threadId(threadNumber).toString());
    }

    private List<String> answerAudits(long threadNumber) {
        return jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'action' = 'thread.answer-changed' AND payload ->> 'targetId' = ?"
                        + " ORDER BY created_at, id",
                String.class,
                threadId(threadNumber).toString());
    }

    private EventEnvelope envelope(UUID eventId) throws Exception {
        var row = jdbc.queryForMap(
                "SELECT event_type, event_version, created_at, payload::text AS payload FROM forum.outbox_events"
                        + " WHERE id = ?",
                eventId);
        return new EventEnvelope(
                eventId,
                (String) row.get("event_type"),
                (Integer) row.get("event_version"),
                ((Timestamp) row.get("created_at")).toInstant(),
                "forum",
                mapper.readTree((String) row.get("payload")));
    }

    // --- PUT /api/v1/forum/threads/{number}/accepted-answer

    @Test
    void acceptAnswer_threadAuthor_marksItShowsItAndPublishesTheEvent() throws Exception {
        send(put(path(thread)), member(ada), accept(1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solved").value(true))
                .andExpect(jsonPath("$.acceptedAnswer.number").value(1))
                .andExpect(jsonPath("$.acceptedAnswer.author.id").value(bob.toString()))
                .andExpect(jsonPath("$.acceptedAnswer.bodyHtml").value("<p>Below the swing low.</p>"))
                .andExpect(jsonPath("$.acceptedAnswer.createdAt").isNotEmpty());

        assertThat(acceptedReply(thread)).isEqualTo(replyId(thread, 1));
        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solved").value(true))
                .andExpect(jsonPath("$.acceptedAnswer.number").value(1));
        var list = read(send(get("/api/v1/public/forum/threads?category=" + slugOf(questions)), null, null)
                .andExpect(status().isOk()));
        assertThat(list.get("items").get(0).get("solved").asBoolean()).isTrue();
        var unanswered =
                read(send(get("/api/v1/public/forum/threads?sort=unanswered&category=" + slugOf(questions)), null, null)
                        .andExpect(status().isOk()));
        assertThat(unanswered.get("total").asLong()).isZero();

        var events = acceptedEvents(thread);
        assertThat(events).hasSize(1);
        var payload = mapper.readTree(events.get(0));
        assertThat(payload.get("threadId").asText()).isEqualTo(threadId(thread).toString());
        assertThat(payload.get("replyId").asText()).isEqualTo(replyId(thread, 1).toString());
        assertThat(payload.get("replyNumber").asInt()).isEqualTo(1);
        assertThat(payload.get("replyAuthorId").asText()).isEqualTo(bob.toString());
        assertThat(payload.get("acceptedBy").asText()).isEqualTo(ada.toString());
        assertThat(jdbc.queryForObject(
                        "SELECT event_version FROM forum.outbox_events WHERE event_type = 'forum.answer.accepted'"
                                + " AND payload ->> 'threadId' = ?",
                        Integer.class,
                        threadId(thread).toString()))
                .isEqualTo(1);
        assertThat(answerAudits(thread)).isEmpty();
    }

    private String slugOf(UUID category) {
        return jdbc.queryForObject("SELECT slug FROM forum.categories WHERE id = ?", String.class, category);
    }

    @Test
    void acceptAnswer_event_notifiesTheReplysAuthorOnceWhenDeliveredTwice() throws Exception {
        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());
        var eventId = jdbc.queryForObject(
                "SELECT id FROM forum.outbox_events WHERE event_type = 'forum.answer.accepted'"
                        + " AND payload ->> 'threadId' = ?",
                UUID.class,
                threadId(thread).toString());
        var event = envelope(eventId);

        events.deliverTo(NOTIFY, event);
        events.deliverTo(NOTIFY, event);

        var rows = jdbc.queryForList(
                "SELECT type, title, link FROM notification.notifications WHERE user_id = ? AND source_event_id = ?",
                bob,
                eventId);
        assertThat(rows).hasSize(1);
        var slug = jdbc.queryForObject("SELECT slug FROM forum.threads WHERE number = ?", String.class, thread);
        assertThat(rows.get(0).get("type")).isEqualTo("ANSWER_ACCEPTED");
        assertThat(rows.get(0).get("link")).isEqualTo("/forum/t/" + thread + "/" + slug + "#reply-1");
        assertThat((String) rows.get(0).get("title")).startsWith("Your answer was accepted: Where do I put my stop");
    }

    @Test
    void acceptAnswer_ownReplySameReplyAndChange_publishOnlyForANewReplyOfSomeoneElse() throws Exception {
        send(put(path(thread)), member(ada), accept(2)).andExpect(status().isOk());
        assertThat(acceptedEvents(thread)).isEmpty();

        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());
        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());
        send(put(path(thread)), member(ada), accept(3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedAnswer.number").value(3));

        var events = acceptedEvents(thread);
        assertThat(events).hasSize(2);
        assertThat(mapper.readTree(events.get(1)).get("replyAuthorId").asText()).isEqualTo(moderator.toString());
        assertThat(acceptedReply(thread)).isEqualTo(replyId(thread, 3));
    }

    @Test
    void acceptAnswer_moderatorOnAnotherMembersThread_writesTheAudit_andALockedThreadStillTakesIt() throws Exception {
        jdbc.update("UPDATE forum.threads SET locked = TRUE WHERE number = ?", thread);

        send(put(path(thread)), moderator(), accept(1)).andExpect(status().isOk());
        send(delete(path(thread)), moderator(), null).andExpect(status().isNoContent());

        var audits = answerAudits(thread);
        assertThat(audits).hasSize(2);
        var first = mapper.readTree(audits.get(0));
        assertThat(first.get("actorId").asText()).isEqualTo(moderator.toString());
        assertThat(first.get("targetType").asText()).isEqualTo("thread");
        assertThat(first.get("before").isNull()).isTrue();
        assertThat(first.get("after").get("replyNumber").asInt()).isEqualTo(1);
        var second = mapper.readTree(audits.get(1));
        assertThat(second.get("before").get("replyNumber").asInt()).isEqualTo(1);
        assertThat(second.get("after").isNull()).isTrue();
        assertThat(acceptedReply(thread)).isNull();
    }

    @Test
    void acceptAnswer_invalidBody_isValidationFailed() throws Exception {
        send(put(path(thread)), member(ada), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(path(thread)), member(ada), accept(-1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(acceptedReply(thread)).isNull();
    }

    @Test
    void acceptAnswer_guestOtherMemberOrMuted_isRefused() throws Exception {
        send(put(path(thread)), null, accept(1)).andExpect(status().isUnauthorized());
        send(put(path(thread)), member(bob), accept(1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(delete(path(thread)), member(bob), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mute(ada);
        send(put(path(thread)), member(ada), accept(1))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        send(delete(path(thread)), member(ada), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        assertThat(acceptedReply(thread)).isNull();
    }

    @Test
    void acceptAnswer_unknownOrHiddenThread_firstPostDeletedOrUnknownReply_isNotFound() throws Exception {
        send(put(path(999_999_999L)), member(ada), accept(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(put(path(thread)), member(ada), accept(0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(put(path(thread)), member(ada), accept(9))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        send(delete("/api/v1/forum/threads/" + thread + "/replies/1"), member(bob), null)
                .andExpect(status().isNoContent());
        send(put(path(thread)), member(ada), accept(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        jdbc.update("UPDATE forum.replies SET status = 'HIDDEN' WHERE id = ?", replyId(thread, 3));
        send(put(path(thread)), member(ada), accept(3))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        send(put(path(thread)), member(ada), accept(2))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(delete(path(thread)), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void acceptAnswer_replyOfAnotherThread_isReplyNotFound() throws Exception {
        var other = startThread(ada, questions, "Another question about stops");
        reply(bob, other);
        reply(bob, other);
        reply(bob, other);
        reply(bob, other);

        send(put(path(thread)), member(ada), accept(4))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
    }

    @Test
    void acceptAnswer_notAQaCategory_isConflict() throws Exception {
        var chat = startThread(ada, talk, "Just chatting about the markets");
        reply(bob, chat);

        send(put(path(chat)), member(ada), accept(1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_A_QA_CATEGORY"));
        send(delete(path(chat)), member(ada), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_A_QA_CATEGORY"));
    }

    @Test
    void acceptAnswer_qaModeTurnedOffLater_keepsTheAnswerShownButRefusesNewMarking() throws Exception {
        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());
        jdbc.update("UPDATE forum.categories SET qa_mode = FALSE WHERE id = ?", questions);

        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solved").value(true))
                .andExpect(jsonPath("$.acceptedAnswer.number").value(1));
        send(put(path(thread)), member(ada), accept(3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_A_QA_CATEGORY"));
    }

    // --- DELETE /api/v1/forum/threads/{number}/accepted-answer

    @Test
    void clearAcceptedAnswer_author_clearsIt_andAgainWithNoneIsNoContent() throws Exception {
        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());

        send(delete(path(thread)), member(ada), null).andExpect(status().isNoContent());
        send(delete(path(thread)), member(ada), null).andExpect(status().isNoContent());

        assertThat(acceptedReply(thread)).isNull();
        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(jsonPath("$.solved").value(false))
                .andExpect(jsonPath("$.acceptedAnswer").isEmpty());
        assertThat(acceptedEvents(thread)).hasSize(1);
    }

    @Test
    void clearAcceptedAnswer_badNumber_isBadRequest_unknownThreadNotFound() throws Exception {
        send(delete("/api/v1/forum/threads/abc/accepted-answer"), member(ada), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        send(delete(path(999_999_999L)), member(ada), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        send(delete(path(thread)), null, null).andExpect(status().isUnauthorized());
    }

    // --- deletion of the accepted Reply, the foreign key, concurrency

    @Test
    void deleteOwnReply_theAcceptedOne_clearsTheAnswerInTheSameTransaction() throws Exception {
        send(put(path(thread)), member(ada), accept(1)).andExpect(status().isOk());

        send(delete("/api/v1/forum/threads/" + thread + "/replies/1"), member(bob), null)
                .andExpect(status().isNoContent());

        assertThat(acceptedReply(thread)).isNull();
        send(get("/api/v1/public/forum/threads/" + thread), null, null)
                .andExpect(jsonPath("$.solved").value(false))
                .andExpect(jsonPath("$.acceptedAnswer").isEmpty());
    }

    @Test
    void foreignKey_refusesAnUnknownReplyAndNullsOnARemovedRow() throws Exception {
        var refused = false;
        try {
            jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE number = ?", UUID.randomUUID(), thread);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            refused = e.getMessage().contains("threads_accepted_reply_fk");
        }
        assertThat(refused).isTrue();

        send(put(path(thread)), member(ada), accept(3)).andExpect(status().isOk());
        jdbc.update("DELETE FROM forum.replies WHERE id = ?", replyId(thread, 3));
        assertThat(acceptedReply(thread)).isNull();
    }

    @Test
    void acceptAnswer_authorAndModeratorAtOnce_endWithOneAcceptedReplyAndNoServerError() throws Exception {
        for (int round = 0; round < 5; round++) {
            var pool = Executors.newFixedThreadPool(2);
            var ready = new CountDownLatch(1);
            try {
                var futures = new ArrayList<Future<Integer>>();
                futures.add(pool.submit(() -> {
                    ready.await();
                    return send(put(path(thread)), member(ada), accept(1))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
                futures.add(pool.submit(() -> {
                    ready.await();
                    return send(put(path(thread)), moderator(), accept(2))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
                ready.countDown();
                for (var future : futures) {
                    assertThat(future.get()).isEqualTo(200);
                }
            } finally {
                pool.shutdownNow();
            }
            assertThat(acceptedReply(thread)).isIn(replyId(thread, 1), replyId(thread, 2));
        }
    }
}
