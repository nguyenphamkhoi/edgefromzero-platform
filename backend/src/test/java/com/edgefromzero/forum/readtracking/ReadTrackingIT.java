package com.edgefromzero.forum.readtracking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.facade.ForumDataExporter;
import com.edgefromzero.forum.readtracking.application.MemberActivityStore;
import com.edgefromzero.forum.readtracking.application.ReadStateStore;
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
import java.time.LocalDate;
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
 * FRM-15 against PostgreSQL (skipped without Docker): the "seen" ping with its five cases, the monotonic position, Unread
 * counts and the first Unread Reply across hidden and deleted Replies, the authors' positions, the Visit data (the
 * 60-second rule, a new day, parallel pings), the exporter and the account-deletion subscriber.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ReadTrackingIT extends PostgresTestBase {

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
    private MemberActivityStore activity;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private String categorySlug;
    private UUID category;
    private long thread;

    @BeforeEach
    void setUp() throws Exception {
        tokens = new TestTokens(issuer);
        ada = account("ada");
        bob = account("bob");
        categorySlug = "c-" + UUID.randomUUID().toString().substring(0, 8);
        category = category(categorySlug);
        thread = startThread(ada, "Where do you put your stop " + categorySlug);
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

    private int reply(long threadNumber, UUID author) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>My answer</p>");
        return read(send(post("/api/v1/forum/threads/" + threadNumber + "/replies"), member(author), body)
                        .andExpect(status().isCreated()))
                .get("number")
                .asInt();
    }

    /** Replies 1 to {@code count} by bob, written directly (the reply endpoint is FRM-04's). */
    private void replies(long threadNumber, int count) {
        var threadId = threadId(threadNumber);
        var now = Timestamp.from(clock.instant());
        for (int number = 1; number <= count; number++) {
            jdbc.update(
                    "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, thread_id,"
                            + " number, author_id, body_html, body_text, status) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                            + " ?, '<p>r</p>', 'r', 'VISIBLE')",
                    UUID.randomUUID(),
                    now,
                    now,
                    threadId,
                    number,
                    bob);
        }
    }

    private void hide(long threadNumber, int number) {
        jdbc.update(
                "UPDATE forum.replies SET status = 'HIDDEN' WHERE thread_id = ? AND number = ?",
                threadId(threadNumber),
                number);
    }

    private void delete(long threadNumber, int number) {
        jdbc.update(
                "UPDATE forum.replies SET deleted_at = ?, body_html = '', body_text = '' WHERE thread_id = ?"
                        + " AND number = ?",
                Timestamp.from(clock.instant()),
                threadId(threadNumber),
                number);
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

    private ResultActions seen(long threadNumber, String token, Integer lastReadNumber) throws Exception {
        var body = mapper.createObjectNode();
        if (lastReadNumber != null) {
            body.put("lastReadNumber", lastReadNumber);
        }
        return send(post("/api/v1/forum/threads/" + threadNumber + "/seen"), token, body);
    }

    private UUID threadId(long threadNumber) {
        return jdbc.queryForObject("SELECT id FROM forum.threads WHERE number = ?", UUID.class, threadNumber);
    }

    private Integer position(UUID user, long threadNumber) {
        return jdbc
                .query(
                        "SELECT last_read_number FROM forum.read_states WHERE user_id = ? AND thread_id = ?",
                        (rs, row) -> rs.getInt(1),
                        user,
                        threadId(threadNumber))
                .stream()
                .findFirst()
                .orElse(null);
    }

    private Map<String, Object> visits(UUID user) {
        return jdbc.queryForMap(
                "SELECT days_visited, read_minutes, last_seen_on FROM forum.member_activity WHERE user_id = ?", user);
    }

    private JsonNode listItem(String token, long threadNumber) throws Exception {
        var page = read(send(get("/api/v1/public/forum/threads?category=" + categorySlug), token, null)
                .andExpect(status().isOk()));
        for (var item : page.get("items")) {
            if (item.get("number").asLong() == threadNumber) {
                return item;
            }
        }
        throw new AssertionError("Thread " + threadNumber + " not listed");
    }

    private JsonNode threadView(String token, long threadNumber) throws Exception {
        return read(send(get("/api/v1/public/forum/threads/" + threadNumber), token, null)
                .andExpect(status().isOk()));
    }

    // --- POST /api/v1/forum/threads/{number}/seen

    @Test
    void markThreadSeen_forwardThenOlder_isStoredMonotonicallyWithVisitData() throws Exception {
        replies(thread, 5);

        seen(thread, member(bob), 3).andExpect(status().isNoContent());
        seen(thread, member(bob), 5).andExpect(status().isNoContent());
        var updated = jdbc.queryForObject(
                "SELECT updated_at FROM forum.read_states WHERE user_id = ? AND thread_id = ?",
                Timestamp.class,
                bob,
                threadId(thread));
        seen(thread, member(bob), 2).andExpect(status().isNoContent());

        assertThat(position(bob, thread)).isEqualTo(5);
        assertThat(jdbc.queryForObject(
                        "SELECT updated_at FROM forum.read_states WHERE user_id = ? AND thread_id = ?",
                        Timestamp.class,
                        bob,
                        threadId(thread)))
                .isEqualTo(updated);
        var visits = visits(bob);
        assertThat(visits.get("days_visited")).isEqualTo(1);
        assertThat(visits.get("read_minutes")).isEqualTo(1);
        assertThat(((java.sql.Date) visits.get("last_seen_on")).toLocalDate())
                .isEqualTo(LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC));
    }

    @Test
    void markThreadSeen_missingNegativeOrAboveTheHighestShownReply_isValidationFailed() throws Exception {
        replies(thread, 4);
        hide(thread, 4);
        delete(thread, 3);

        seen(thread, member(bob), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        seen(thread, member(bob), -1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        seen(thread, member(bob), 4)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(position(bob, thread)).isNull();

        seen(thread, member(bob), 3).andExpect(status().isNoContent());
        assertThat(position(bob, thread)).isEqualTo(3);
    }

    @Test
    void markThreadSeen_guest_isUnauthenticated() throws Exception {
        seen(thread, null, 0).andExpect(status().isUnauthorized());
    }

    @Test
    void markThreadSeen_unknownOrHiddenThread_isThreadNotFound() throws Exception {
        seen(999_999_999L, member(bob), 0)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);
        seen(thread, member(bob), 0)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("THREAD_NOT_FOUND"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.member_activity WHERE user_id = ?", Long.class, bob))
                .isZero();
    }

    @Test
    void markThreadSeen_mutedOrUnverifiedMember_stillReads() throws Exception {
        replies(thread, 2);
        mute(bob);

        seen(thread, member(bob), 2).andExpect(status().isNoContent());
        var carl = account("carl");
        seen(thread, unverified(carl), 1).andExpect(status().isNoContent());

        assertThat(position(bob, thread)).isEqualTo(2);
        assertThat(position(carl, thread)).isEqualTo(1);
    }

    @Test
    void markThreadSeen_tenParallelPings_countOneMinuteAndOneDay() throws Exception {
        replies(thread, 10);
        int pings = 10;
        var pool = Executors.newFixedThreadPool(pings);
        var ready = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Integer>>();
            for (int i = 1; i <= pings; i++) {
                var number = i;
                futures.add(pool.submit(() -> {
                    ready.await();
                    return seen(thread, member(bob), number)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            ready.countDown();
            for (var future : futures) {
                assertThat(future.get()).isEqualTo(204);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(position(bob, thread)).isEqualTo(10);
        assertThat(visits(bob).get("read_minutes")).isEqualTo(1);
        assertThat(visits(bob).get("days_visited")).isEqualTo(1);
    }

    // --- Visit data rules at the store, with chosen instants

    @Test
    void countReadingMinute_at59Seconds_countsNothing_at60Seconds_countsOne() {
        var user = UUID.randomUUID();
        var start = Instant.parse("2026-12-11T10:00:00Z");
        activity.recordVisit(user, LocalDate.of(2026, 12, 11));

        assertThat(activity.countReadingMinute(user, start, start.minusSeconds(60)))
                .isTrue();
        var at59 = start.plusSeconds(59);
        assertThat(activity.countReadingMinute(user, at59, at59.minusSeconds(60)))
                .isFalse();
        var at60 = start.plusSeconds(60);
        assertThat(activity.countReadingMinute(user, at60, at60.minusSeconds(60)))
                .isTrue();

        assertThat(activity.find(user).orElseThrow().readMinutes()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "SELECT last_counted_at FROM forum.member_activity WHERE user_id = ?", Timestamp.class, user))
                .isEqualTo(Timestamp.from(at60));
    }

    @Test
    void recordVisit_sameDayAgain_keepsTheCount_aNewDay_addsOne() {
        var user = UUID.randomUUID();

        activity.recordVisit(user, LocalDate.of(2026, 12, 11));
        activity.recordVisit(user, LocalDate.of(2026, 12, 11));
        assertThat(activity.find(user).orElseThrow())
                .isEqualTo(new MemberActivityStore.ExportedActivity(1, 0, LocalDate.of(2026, 12, 11)));

        activity.recordVisit(user, LocalDate.of(2026, 12, 12));
        assertThat(activity.find(user).orElseThrow())
                .isEqualTo(new MemberActivityStore.ExportedActivity(2, 0, LocalDate.of(2026, 12, 12)));
    }

    // --- Unread counts and the first Unread Reply on the public reads

    @Test
    void listThreads_unreadCountsAcrossHiddenAndDeletedReplies_guestSeesNone() throws Exception {
        replies(thread, 6);
        hide(thread, 3);
        delete(thread, 4);
        var never = startThread(ada, "A thread bob never opened " + categorySlug);
        replies(never, 3);
        hide(never, 1);
        seen(thread, member(bob), 1).andExpect(status().isNoContent());

        var opened = listItem(member(bob), thread);
        assertThat(opened.at("/readState/lastReadNumber").asInt()).isEqualTo(1);
        assertThat(opened.at("/readState/unreadCount").asInt()).isEqualTo(3);
        var unopened = listItem(member(bob), never);
        assertThat(unopened.at("/readState/lastReadNumber").isNull()).isTrue();
        assertThat(unopened.at("/readState/unreadCount").asInt()).isEqualTo(2);

        var guest = listItem(null, thread);
        assertThat(guest.path("readState").isNull() || guest.path("readState").isMissingNode())
                .isTrue();
        var guestView = threadView(null, thread);
        assertThat(guestView.path("firstUnread").isNull()
                        || guestView.path("firstUnread").isMissingNode())
                .isTrue();
    }

    @Test
    void getThread_firstUnreadOnA45ReplyThread_isOnThePageTheReplyListShows() throws Exception {
        replies(thread, 45);
        hide(thread, 5);
        delete(thread, 10);
        delete(thread, 42);

        seen(thread, member(bob), 40).andExpect(status().isNoContent());
        var first = threadView(member(bob), thread).get("firstUnread");
        // 41 is the first Unread Reply; 39 shown Replies come before it (5 hidden, the placeholder 10 counted).
        assertThat(first.get("number").asInt()).isEqualTo(41);
        assertThat(first.get("page").asInt()).isEqualTo(1);
        var pageOne = read(send(get("/api/v1/public/forum/threads/" + thread + "/replies?page=1"), null, null)
                .andExpect(status().isOk()));
        assertThat(pageOne.at("/items/19/number").asInt()).isEqualTo(41);

        seen(thread, member(bob), 41).andExpect(status().isNoContent());
        first = threadView(member(bob), thread).get("firstUnread");
        // 42 is deleted, so 43 is next; 41 shown Replies come before it (the placeholders 10 and 42 among them).
        assertThat(first.get("number").asInt()).isEqualTo(43);
        assertThat(first.get("page").asInt()).isEqualTo(2);
        var pageTwo = read(send(get("/api/v1/public/forum/threads/" + thread + "/replies?page=2"), null, null)
                .andExpect(status().isOk()));
        assertThat(pageTwo.at("/items/1/number").asInt()).isEqualTo(43);

        seen(thread, member(bob), 45).andExpect(status().isNoContent());
        assertThat(threadView(member(bob), thread).get("firstUnread").isNull()).isTrue();
    }

    // --- the authors' positions

    @Test
    void authors_startAtZero_andTheirOwnReplyNeverMarksOthersAsRead() throws Exception {
        assertThat(position(ada, thread)).isZero();

        assertThat(reply(thread, bob)).isEqualTo(1);
        assertThat(position(bob, thread)).isEqualTo(1);

        assertThat(reply(thread, ada)).isEqualTo(2);
        assertThat(position(ada, thread)).isZero();

        assertThat(reply(thread, bob)).isEqualTo(3);
        assertThat(position(bob, thread)).isEqualTo(1);

        seen(thread, member(ada), 3).andExpect(status().isNoContent());
        assertThat(reply(thread, ada)).isEqualTo(4);
        assertThat(position(ada, thread)).isEqualTo(4);
        assertThat(listItem(member(ada), thread).at("/readState/unreadCount").asInt())
                .isZero();
    }

    // --- export and account deletion

    @Test
    void exporter_addsVisitDataAndReadPositions() throws Exception {
        replies(thread, 2);
        seen(thread, member(bob), 2).andExpect(status().isNoContent());

        var data = (Map<?, ?>) exporter.export(bob).data();

        var visit = (MemberActivityStore.ExportedActivity) data.get("activity");
        assertThat(visit.daysVisited()).isEqualTo(1);
        assertThat(visit.readMinutes()).isEqualTo(1);
        assertThat(data.get("readThreads")).isEqualTo(List.of(new ReadStateStore.ExportedReadThread(thread, 2)));
        assertThat(((Map<?, ?>) exporter.export(account("dan")).data()).get("activity"))
                .isNull();
    }

    @Test
    void accountDeletion_deletesReadStatesAndVisitData_once() throws Exception {
        replies(thread, 2);
        seen(thread, member(bob), 2).andExpect(status().isNoContent());
        seen(thread, member(ada), 1).andExpect(status().isNoContent());
        var payload = mapper.createObjectNode().put("userId", bob.toString());
        var event =
                new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);

        events.deliverTo(ForumAccountDeletion.NAME, event);
        events.deliverTo(ForumAccountDeletion.NAME, event);

        assertThat(position(bob, thread)).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.member_activity WHERE user_id = ?", Long.class, bob))
                .isZero();
        assertThat(position(ada, thread)).isEqualTo(1);
        assertThat(visits(ada).get("read_minutes")).isEqualTo(1);
    }
}
