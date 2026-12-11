package com.edgefromzero.forum.reaction;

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
import com.edgefromzero.forum.reaction.application.ReactionStore;
import com.edgefromzero.forum.reaction.domain.ReactionTarget;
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
import java.time.Instant;
import java.util.ArrayList;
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
 * FRM-06 against PostgreSQL (skipped without Docker): the two toggle endpoints with their cases, simultaneous toggles,
 * the Reactions in Thread and Reply reads (counts for everyone, {@code mine} for the caller), the "top" sort across the
 * period edge, the exporter and the account-deletion subscriber. No event is written.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ReactionsIT extends PostgresTestBase {

    private static final String THREADS = "/api/v1/forum/threads/";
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
    private InProcessEvents events;

    @Autowired
    private ForumDataExporter exporter;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private String tag;
    private UUID category;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada");
        bob = account("bob");
        category = category("r-" + tag);
        thread = startThread(ada, "Which stop do you use " + tag);
    }

    // --- fixtures

    private UUID account(String prefix) {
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
        jdbc.update(
                "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                id,
                Role.MEMBER.name(),
                now);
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
        var body = mapper.createObjectNode().put("bodyHtml", "<p>An answer</p>");
        return read(send(post(THREADS + threadNumber + "/replies"), member(author), body)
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

    private String unverified(UUID id) {
        return "Bearer " + tokens.of(id, false, false, Role.MEMBER);
    }

    private static String onThread(long number) {
        return THREADS + number + "/reactions";
    }

    private static String onReply(long number, int replyNumber) {
        return THREADS + number + "/replies/" + replyNumber + "/reactions";
    }

    private JsonNode kind(String kind) {
        return mapper.createObjectNode().put("kind", kind);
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

    private long rows(ReactionTarget type, UUID targetId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM forum.reactions WHERE target_type = ? AND target_id = ?",
                Long.class,
                type.name(),
                targetId);
    }

    /** {@code count} Reactions of distinct members on the target, created at {@code at}. */
    private void reactions(ReactionTarget type, UUID targetId, int count, Instant at) {
        for (int i = 0; i < count; i++) {
            jdbc.update(
                    "INSERT INTO forum.reactions (target_type, target_id, user_id, kind, created_at)"
                            + " VALUES (?, ?, ?, 'heart', ?)",
                    type.name(),
                    targetId,
                    UUID.randomUUID(),
                    Timestamp.from(at));
        }
    }

    private List<Long> top(String period) throws Exception {
        var request = get(PUBLIC).param("category", "r-" + tag).param("sort", "top");
        if (period != null) {
            request.param("period", period);
        }
        var page = read(send(request, null, null).andExpect(status().isOk()));
        var numbers = new ArrayList<Long>();
        page.get("items").forEach(item -> numbers.add(item.get("number").asLong()));
        return numbers;
    }

    // --- POST /api/v1/forum/threads/{number}/reactions

    @Test
    void toggleThreadReaction_onThenOff_isCountedAndShownInTheThreadRead() throws Exception {
        send(post(onThread(thread)), member(bob), kind("heart"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.heart").value(1))
                .andExpect(jsonPath("$.counts.thumbs_up").value(0))
                .andExpect(jsonPath("$.mine[0]").value("heart"));
        send(post(onThread(thread)), member(bob), kind("thumbs_up"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine.length()").value(2));

        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reactions.counts.heart").value(1))
                .andExpect(jsonPath("$.reactions.counts.thumbs_up").value(1))
                .andExpect(jsonPath("$.reactions.mine.length()").value(0));
        send(get(PUBLIC + "/" + thread), member(bob), null)
                .andExpect(jsonPath("$.reactions.mine[0]").value("thumbs_up"))
                .andExpect(jsonPath("$.reactions.mine[1]").value("heart"));
        send(get(PUBLIC + "/" + thread), member(ada), null)
                .andExpect(jsonPath("$.reactions.mine.length()").value(0));

        send(post(onThread(thread)), member(bob), kind("heart"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.heart").value(0))
                .andExpect(jsonPath("$.mine[0]").value("thumbs_up"));
        assertThat(rows(ReactionTarget.THREAD, threadId(thread))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.outbox_events WHERE payload ->> 'threadId' = ?",
                        Long.class,
                        threadId(thread).toString()))
                .isZero();
    }

    @Test
    void toggleThreadReaction_anotherMembersReaction_leavesTheCallersCountsAndTheEditShowsThem() throws Exception {
        var cy = account("cy");
        send(post(onThread(thread)), member(cy), kind("bulb")).andExpect(status().isOk());

        send(post(onThread(thread)), member(bob), kind("bulb"))
                .andExpect(jsonPath("$.counts.bulb").value(2))
                .andExpect(jsonPath("$.mine[0]").value("bulb"));
        send(post(onThread(thread)), member(cy), kind("bulb"))
                .andExpect(jsonPath("$.counts.bulb").value(1))
                .andExpect(jsonPath("$.mine.length()").value(0));

        var edit = mapper.createObjectNode()
                .put("title", "Which stop do you use, edited " + tag)
                .put("bodyHtml", "<p>A question, edited</p>")
                .put("version", 0);
        send(put(THREADS + thread), member(ada), edit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reactions.counts.bulb").value(1))
                .andExpect(jsonPath("$.reactions.mine.length()").value(0));
    }

    @Test
    void toggleThreadReaction_unknownOrMissingKind_isValidationFailed() throws Exception {
        send(post(onThread(thread)), member(bob), kind("fire"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(onThread(thread)), member(bob), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(rows(ReactionTarget.THREAD, threadId(thread))).isZero();
    }

    @Test
    void toggleThreadReaction_guestUnverifiedOrMuted_isRefused() throws Exception {
        send(post(onThread(thread)), null, kind("heart")).andExpect(status().isUnauthorized());
        send(post(onThread(thread)), unverified(bob), kind("heart"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mute(bob);
        send(post(onThread(thread)), member(bob), kind("heart"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
        assertThat(rows(ReactionTarget.THREAD, threadId(thread))).isZero();
    }

    @Test
    void toggleThreadReaction_unknownOrHiddenThread_isNotFound_lockedTakesReactions() throws Exception {
        send(post(onThread(999_999_999L)), member(bob), kind("heart"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET locked = TRUE WHERE number = ?", thread);
        send(post(onThread(thread)), member(bob), kind("heart")).andExpect(status().isOk());
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        send(post(onThread(thread)), member(bob), kind("heart"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void toggleThreadReaction_ownThread_isConflict() throws Exception {
        send(post(onThread(thread)), member(ada), kind("heart"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_POST_REACTION"));
        assertThat(rows(ReactionTarget.THREAD, threadId(thread))).isZero();
    }

    @Test
    void toggleThreadReaction_simultaneousTogglesOfOneKind_endInOneRowOrNone_neverAnError() throws Exception {
        int callers = 8;
        var pool = Executors.newFixedThreadPool(callers);
        var ready = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Integer>>();
            for (int i = 0; i < callers; i++) {
                futures.add(pool.submit(() -> {
                    ready.await();
                    return send(post(onThread(thread)), member(bob), kind("target"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            ready.countDown();
            for (var future : futures) {
                assertThat(future.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(rows(ReactionTarget.THREAD, threadId(thread))).isBetween(0L, 1L);
    }

    // --- POST /api/v1/forum/threads/{number}/replies/{replyNumber}/reactions

    @Test
    void toggleReplyReaction_onThenOff_isShownInTheReplyList() throws Exception {
        var number = reply(bob, thread);
        reply(ada, thread);

        send(post(onReply(thread, number)), member(ada), kind("laugh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.laugh").value(1))
                .andExpect(jsonPath("$.mine[0]").value("laugh"));

        send(get(PUBLIC + "/" + thread + "/replies"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].reactions.counts.laugh").value(1))
                .andExpect(jsonPath("$.items[0].reactions.mine.length()").value(0))
                .andExpect(jsonPath("$.items[1].reactions.counts.laugh").value(0));
        send(get(PUBLIC + "/" + thread + "/replies"), member(ada), null)
                .andExpect(jsonPath("$.items[0].reactions.mine[0]").value("laugh"));
        send(get(PUBLIC + "/" + thread), null, null)
                .andExpect(jsonPath("$.reactions.counts.laugh").value(0));

        send(post(onReply(thread, number)), member(ada), kind("laugh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.laugh").value(0))
                .andExpect(jsonPath("$.mine.length()").value(0));
        assertThat(rows(ReactionTarget.REPLY, replyId(thread, number))).isZero();
    }

    @Test
    void toggleReplyReaction_unknownKind_isValidationFailed() throws Exception {
        var number = reply(bob, thread);

        send(post(onReply(thread, number)), member(ada), kind("Heart"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void toggleReplyReaction_guestOrMuted_isRefused() throws Exception {
        var number = reply(bob, thread);

        send(post(onReply(thread, number)), null, kind("heart")).andExpect(status().isUnauthorized());
        mute(ada);
        send(post(onReply(thread, number)), member(ada), kind("heart"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_MUTED"));
    }

    @Test
    void toggleReplyReaction_unknownDeletedOrHiddenReply_isReplyNotFound() throws Exception {
        var deleted = reply(bob, thread);
        var hidden = reply(bob, thread);
        send(delete(THREADS + thread + "/replies/" + deleted), member(bob), null)
                .andExpect(status().isNoContent());
        jdbc.update("UPDATE forum.replies SET status = 'HIDDEN' WHERE id = ?", replyId(thread, hidden));

        for (var target : List.of(99, deleted, hidden)) {
            send(post(onReply(thread, target)), member(ada), kind("heart"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REPLY_NOT_FOUND"));
        }
        send(post(onReply(999_999_999L, 1)), member(ada), kind("heart"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
    }

    @Test
    void toggleReplyReaction_ownReply_isConflict() throws Exception {
        var number = reply(bob, thread);

        send(post(onReply(thread, number)), member(bob), kind("heart"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWN_POST_REACTION"));
    }

    // --- GET /api/v1/public/forum/threads?sort=top

    @Test
    void listThreads_top_ordersByReactionsInThePeriod_acrossTheEdge_tiesByActivity() throws Exception {
        var a = thread;
        var b = startThread(bob, "Second thread for top " + tag);
        var c = startThread(bob, "Third thread for top " + tag);
        var hiddenThread = startThread(bob, "Hidden thread for top " + tag);
        var now = clock.instant();
        var weekEdge = now.minus(Duration.ofDays(7));
        // a: one on the first post and one on a reply just inside the week.
        reactions(ReactionTarget.THREAD, threadId(a), 1, now.minus(Duration.ofHours(1)));
        reactions(ReactionTarget.REPLY, replyId(a, reply(bob, a)), 1, weekEdge.plus(Duration.ofMinutes(2)));
        // b: three just outside the week, inside the month.
        reactions(ReactionTarget.THREAD, threadId(b), 3, weekEdge.minus(Duration.ofMinutes(2)));
        // c: the newest activity, but its Reactions are on a hidden Reply and do not count.
        var hiddenReply = reply(ada, c);
        reactions(ReactionTarget.REPLY, replyId(c, hiddenReply), 5, now.minus(Duration.ofHours(1)));
        jdbc.update("UPDATE forum.replies SET status = 'HIDDEN' WHERE id = ?", replyId(c, hiddenReply));
        // A hidden thread is left out whatever its Reactions.
        reactions(ReactionTarget.THREAD, threadId(hiddenThread), 9, now.minus(Duration.ofHours(1)));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", hiddenThread);
        // b's activity is older than c's, so the zero-Reaction tie in the week puts c first.
        jdbc.update(
                "UPDATE forum.threads SET last_reply_at = ? WHERE number = ?",
                Timestamp.from(now.minus(Duration.ofDays(1))),
                b);

        assertThat(top(null)).containsExactly(a, c, b);
        assertThat(top("week")).containsExactly(a, c, b);
        assertThat(top("month")).containsExactly(b, a, c);
        assertThat(top("all")).containsExactly(b, a, c);
        send(get(PUBLIC).param("category", "r-" + tag).param("sort", "top"), null, null)
                .andExpect(jsonPath("$.total").value(3));
    }

    // --- export and account deletion

    @Test
    void exporter_listsTheMembersReactions_andAccountDeletionKeepsThem() throws Exception {
        var number = reply(ada, thread);
        send(post(onThread(thread)), member(bob), kind("heart")).andExpect(status().isOk());
        send(post(onReply(thread, number)), member(bob), kind("bulb")).andExpect(status().isOk());

        var data = (Map<?, ?>) exporter.export(bob).data();

        @SuppressWarnings("unchecked")
        var reactions = (List<ReactionStore.ExportedReaction>) data.get("reactions");
        assertThat(reactions).hasSize(2);
        assertThat(reactions)
                .anySatisfy(r -> {
                    assertThat(r.targetType()).isEqualTo(ReactionTarget.THREAD);
                    assertThat(r.threadNumber()).isEqualTo(thread);
                    assertThat(r.replyNumber()).isNull();
                    assertThat(r.kind()).isEqualTo("heart");
                })
                .anySatisfy(r -> {
                    assertThat(r.targetType()).isEqualTo(ReactionTarget.REPLY);
                    assertThat(r.replyNumber()).isEqualTo(number);
                    assertThat(r.kind()).isEqualTo("bulb");
                });
        assertThat((List<?>) ((Map<?, ?>) exporter.export(ada).data()).get("reactions"))
                .isEmpty();

        var payload = mapper.createObjectNode().put("userId", bob.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.reactions WHERE user_id = ?", Long.class, bob))
                .isEqualTo(2);
    }
}
