package com.edgefromzero.forum.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.forum.facade.ForumActivity.MemberActivity;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * FRM-13 against PostgreSQL (skipped without Docker): each count of {@code ForumActivity} with a hidden, a pending and a
 * deleted post and posts of a hidden Thread, two Members whose numbers do not mix, the upheld Reports and the Visit data,
 * and the two public endpoints with their cases. Posts are planted as rows, so each status is set directly.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ForumActivityIT extends PostgresTestBase {

    private static final String MEMBERS = "/api/v1/public/forum/members/";
    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private ForumActivity activity;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Clock clock;

    private UUID category;
    private Instant start;
    private int tick;

    /** The planted posts of {@link #plantFixture()}. */
    private record Fixture(UUID ada, UUID bob, UUID cat, Post adaThread, Post adaHiddenThread, Post adaReply) {}

    private record Post(UUID id, long threadNumber, int replyNumber) {}

    @BeforeEach
    void setUp() {
        start = clock.instant().minus(Duration.ofDays(1));
        tick = 0;
        category = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Activity',"
                        + " 0, '#aabbcc', 'EVERYONE', TRUE)",
                category,
                now,
                now,
                "act-" + UUID.randomUUID().toString().substring(0, 8));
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

    private String handle(UUID id) {
        return jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, id);
    }

    /** Each planted post is a second later than the one before, so "newest first" is fixed. */
    private Timestamp next() {
        return Timestamp.from(start.plusSeconds(++tick));
    }

    private Post thread(UUID author, String status, boolean deleted, String body) {
        var id = UUID.randomUUID();
        var at = next();
        var number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " number, slug, category_id, author_id, title, first_body_html, first_body_text, status,"
                        + " last_reply_at) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'activity-thread', ?, ?,"
                        + " 'An activity thread', '<p>body</p>', ?, ?, ?)",
                id,
                at,
                at,
                deleted ? at : null,
                number,
                category,
                author,
                body,
                status,
                at);
        return new Post(id, number, 0);
    }

    private Post thread(UUID author, String status, boolean deleted) {
        return thread(author, status, deleted, "The first post");
    }

    private Post reply(Post thread, int number, UUID author, String status, boolean deleted) {
        var id = UUID.randomUUID();
        var at = next();
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " thread_id, number, author_id, body_html, body_text, status) VALUES (?, ?, ?, 'it', 'it', 0,"
                        + " ?, ?, ?, ?, '<p>r</p>', ?, ?)",
                id,
                at,
                at,
                deleted ? at : null,
                thread.id(),
                number,
                author,
                deleted ? "" : "A reply " + number,
                status);
        return new Post(id, thread.threadNumber(), number);
    }

    private void react(Post post, UUID user, String kind) {
        jdbc.update(
                "INSERT INTO forum.reactions (target_type, target_id, user_id, kind, created_at) VALUES (?, ?, ?, ?, ?)",
                post.replyNumber() == 0 ? "THREAD" : "REPLY",
                post.id(),
                user,
                kind,
                next());
    }

    private void accept(Post thread, Post reply) {
        jdbc.update("UPDATE forum.threads SET accepted_reply_id = ? WHERE id = ?", reply.id(), thread.id());
    }

    private void upheldReport(String targetType, UUID targetId, UUID reporter, Timestamp decidedAt) {
        var at = next();
        jdbc.update(
                "INSERT INTO forum.reports (id, created_at, updated_at, created_by, updated_by, target_type, target_id,"
                        + " reporter_id, reason, status, decided_by, decided_at, decision) VALUES (?, ?, ?, 'it', 'it',"
                        + " ?, ?, ?, 'SPAM', 'UPHELD', ?, ?, 'HIDE')",
                UUID.randomUUID(),
                at,
                at,
                targetType,
                targetId,
                reporter,
                UUID.randomUUID(),
                decidedAt);
    }

    /**
     * Ada: one shown Thread (two Reactions), a hidden, a pending and a deleted Thread (a Reaction each); in Bob's Thread one
     * shown Reply (a Reaction, accepted), a hidden, a pending and a deleted Reply (a Reaction each, the hidden one the
     * Accepted answer of Bob's second Thread); a shown Reply in Bob's hidden Thread (a Reaction, accepted there). Bob: two
     * shown Threads (one Reaction from Ada) and one shown Reply in Ada's Thread.
     */
    private Fixture plantFixture() {
        var ada = account("ada");
        var bob = account("bob");
        var cat = account("cat");
        var adaThread = thread(ada, "VISIBLE", false);
        react(adaThread, bob, "thumbs_up");
        react(adaThread, cat, "heart");
        var adaHidden = thread(ada, "HIDDEN", false);
        react(adaHidden, bob, "thumbs_up");
        react(thread(ada, "PENDING_APPROVAL", false), bob, "thumbs_up");
        react(thread(ada, "VISIBLE", true), bob, "thumbs_up");

        var bobThread = thread(bob, "VISIBLE", false);
        react(bobThread, ada, "bulb");
        var bobSecond = thread(bob, "VISIBLE", false);
        var bobHidden = thread(bob, "HIDDEN", false);
        var adaReply = reply(bobThread, 1, ada, "VISIBLE", false);
        react(adaReply, bob, "target");
        accept(bobThread, adaReply);
        var hiddenReply = reply(bobSecond, 1, ada, "HIDDEN", false);
        react(hiddenReply, bob, "target");
        accept(bobSecond, hiddenReply);
        react(reply(bobThread, 2, ada, "PENDING_APPROVAL", false), bob, "target");
        react(reply(bobThread, 3, ada, "VISIBLE", true), bob, "target");
        var inHiddenThread = reply(bobHidden, 1, ada, "VISIBLE", false);
        react(inHiddenThread, bob, "laugh");
        accept(bobHidden, inHiddenThread);
        reply(adaThread, 1, bob, "VISIBLE", false);
        return new Fixture(ada, bob, cat, adaThread, adaHidden, adaReply);
    }

    private ResultActions getAs(String url, String token) throws Exception {
        var request = get(url);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private JsonNode list(UUID member, String kind) throws Exception {
        return read(
                getAs(MEMBERS + handle(member) + "/activity?kind=" + kind, null).andExpect(status().isOk()));
    }

    private List<String> links(JsonNode page) {
        var links = new ArrayList<String>();
        page.get("items")
                .forEach(item -> links.add(item.get("threadNumber").asLong()
                        + (item.hasNonNull("replyNumber")
                                ? "#" + item.get("replyNumber").asInt()
                                : "")));
        return links;
    }

    // --- ForumActivity

    @Test
    void activityOf_eachCount_leavesOutHiddenPendingDeletedPostsAndPostsOfHiddenThreads() {
        var f = plantFixture();

        var ada = activity.activityOf(Set.of(f.ada())).get(f.ada());

        assertThat(ada.threads()).isEqualTo(1);
        assertThat(ada.replies()).isEqualTo(1);
        assertThat(ada.reactionsReceived()).isEqualTo(3);
        assertThat(ada.acceptedAnswers()).isEqualTo(1);
    }

    @Test
    void activityOf_twoMembers_numbersDoNotMix() {
        var f = plantFixture();

        var found = activity.activityOf(Set.of(f.ada(), f.bob(), f.cat()));

        assertThat(found.get(f.ada())).isEqualTo(new MemberActivity(1, 1, 3, 1, 0, 0, 0, null));
        assertThat(found.get(f.bob())).isEqualTo(new MemberActivity(2, 1, 1, 0, 0, 0, 0, null));
        assertThat(found.get(f.cat())).isEqualTo(MemberActivity.NONE);
    }

    @Test
    void activityOf_upheldReportsAndVisitData_areCountedPerMember() {
        var f = plantFixture();
        var decided = next();
        upheldReport("THREAD", f.adaHiddenThread().id(), f.bob(), decided);
        upheldReport("THREAD", f.adaHiddenThread().id(), f.cat(), decided);
        upheldReport("MEMBER", f.ada(), f.bob(), next());
        jdbc.update(
                "INSERT INTO forum.member_activity (user_id, days_visited, read_minutes, last_seen_on) VALUES (?, 4, 9, ?)",
                f.ada(),
                Date.valueOf(DAY));

        var found = activity.activityOf(Set.of(f.ada(), f.bob()));

        assertThat(found.get(f.ada()).daysVisited()).isEqualTo(4);
        assertThat(found.get(f.ada()).readMinutes()).isEqualTo(9);
        assertThat(found.get(f.ada()).lastSeenOn()).isEqualTo(DAY);
        // two Reports closed by one decision count once (FRM-12's upheldAgainst counts decisions), plus the profile's
        assertThat(found.get(f.ada()).upheldReports()).isEqualTo(2);
        assertThat(found.get(f.bob()).upheldReports()).isZero();
        assertThat(found.get(f.bob()).lastSeenOn()).isNull();
    }

    @Test
    void activityOf_hideAndRestore_changesTheNumbersAtTheNextRead() {
        var f = plantFixture();
        jdbc.update(
                "UPDATE forum.threads SET status = 'HIDDEN' WHERE id = ?",
                f.adaThread().id());
        jdbc.update(
                "UPDATE forum.replies SET status = 'HIDDEN' WHERE id = ?",
                f.adaReply().id());

        var hidden = activity.activityOf(Set.of(f.ada(), f.bob())).get(f.ada());

        assertThat(hidden).isEqualTo(new MemberActivity(0, 0, 0, 0, 0, 0, 0, null));
        assertThat(activity.activityOf(Set.of(f.bob())).get(f.bob()).replies())
                .as("Bob's reply sits in Ada's hidden thread")
                .isZero();
        jdbc.update(
                "UPDATE forum.threads SET status = 'VISIBLE' WHERE id = ?",
                f.adaThread().id());
        jdbc.update(
                "UPDATE forum.replies SET status = 'VISIBLE' WHERE id = ?",
                f.adaReply().id());

        assertThat(activity.activityOf(Set.of(f.ada())).get(f.ada()))
                .isEqualTo(new MemberActivity(1, 1, 3, 1, 0, 0, 0, null));
    }

    @Test
    void activityOf_pendingApprovalPosts_areLeftOutOfCountsAndListsUntilApproved() throws Exception {
        var dan = account("dan");
        var eve = account("eve");
        var shown = thread(eve, "VISIBLE", false);
        var pendingThread = thread(dan, "PENDING_APPROVAL", false);
        react(pendingThread, eve, "heart");
        var pendingReply = reply(shown, 1, dan, "PENDING_APPROVAL", false);
        react(pendingReply, eve, "heart");
        accept(shown, pendingReply);

        assertThat(activity.activityOf(Set.of(dan)).get(dan)).isEqualTo(MemberActivity.NONE);
        for (var kind : List.of("THREADS", "REPLIES", "ACCEPTED", "REACTED")) {
            assertThat(list(dan, kind).get("total").asLong()).as(kind).isZero();
        }
        mvc.perform(get(MEMBERS + handle(dan) + "/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads").value(0))
                .andExpect(jsonPath("$.replies").value(0))
                .andExpect(jsonPath("$.acceptedAnswers").value(0))
                .andExpect(jsonPath("$.reactionsReceived.total").value(0));

        jdbc.update("UPDATE forum.threads SET status = 'VISIBLE' WHERE id = ?", pendingThread.id());
        jdbc.update("UPDATE forum.replies SET status = 'VISIBLE' WHERE id = ?", pendingReply.id());

        assertThat(activity.activityOf(Set.of(dan)).get(dan)).isEqualTo(new MemberActivity(1, 1, 2, 1, 0, 0, 0, null));
        assertThat(list(dan, "REACTED").get("total").asLong()).isEqualTo(2);
    }

    // --- GET /summary

    @Test
    void getMemberForumSummary_member_answersShownCountsByKindWithoutVisitDataOrReports() throws Exception {
        var f = plantFixture();
        upheldReport("MEMBER", f.ada(), f.bob(), next());
        jdbc.update(
                "INSERT INTO forum.member_activity (user_id, days_visited, read_minutes, last_seen_on) VALUES (?, 4, 9, ?)",
                f.ada(),
                Date.valueOf(DAY));

        var body = read(getAs(MEMBERS + handle(f.ada()) + "/summary", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads").value(1))
                .andExpect(jsonPath("$.replies").value(1))
                .andExpect(jsonPath("$.acceptedAnswers").value(1))
                .andExpect(jsonPath("$.reactionsReceived.total").value(3))
                .andExpect(jsonPath("$.reactionsReceived.byKind.thumbs_up").value(1))
                .andExpect(jsonPath("$.reactionsReceived.byKind.heart").value(1))
                .andExpect(jsonPath("$.reactionsReceived.byKind.target").value(1))
                .andExpect(jsonPath("$.reactionsReceived.byKind.laugh").value(0)));

        assertThat(body.fieldNames())
                .toIterable()
                .containsExactlyInAnyOrder("threads", "replies", "reactionsReceived", "acceptedAnswers");
    }

    @Test
    void getMemberForumSummary_handleInUpperCaseAndBannedMember_isShown() throws Exception {
        var ada = account("ada");
        thread(ada, "VISIBLE", false);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN', 'Spam', 'it')",
                UUID.randomUUID(),
                now,
                now,
                ada);

        getAs(MEMBERS + handle(ada).toUpperCase() + "/summary", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threads").value(1));
    }

    @Test
    void getMemberForumSummary_unknownHandleOrDeletedAccount_isNotFound() throws Exception {
        getAs(MEMBERS + "nobody" + UUID.randomUUID().toString().substring(0, 8) + "/summary", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        var gone = account("gone");
        var handle = handle(gone);
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", gone);

        getAs(MEMBERS + handle + "/summary", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- GET /activity

    @Test
    void listMemberForumActivity_threads_onlyShownOnesNewestFirstWithLinkFieldsAndExcerpt() throws Exception {
        var f = plantFixture();
        var later = thread(f.ada(), "VISIBLE", false, "x".repeat(300));

        var page = list(f.ada(), "THREADS");

        assertThat(links(page))
                .containsExactly(
                        String.valueOf(later.threadNumber()),
                        String.valueOf(f.adaThread().threadNumber()));
        assertThat(page.get("total").asLong()).isEqualTo(2);
        var first = page.get("items").get(0);
        assertThat(first.get("kind").asText()).isEqualTo("THREAD");
        assertThat(first.get("threadSlug").asText()).isEqualTo("activity-thread");
        assertThat(first.get("threadTitle").asText()).isEqualTo("An activity thread");
        assertThat(first.get("excerpt").asText()).hasSize(200);
        assertThat(page.get("items").get(1).get("reactionCount").asLong()).isEqualTo(2);
    }

    @Test
    void listMemberForumActivity_repliesAcceptedAndReacted_leaveOutHiddenContent() throws Exception {
        var f = plantFixture();
        var second = reply(f.adaThread(), 2, f.ada(), "VISIBLE", false);
        react(second, f.bob(), "heart");
        react(second, f.cat(), "heart");
        react(second, f.bob(), "bulb");

        var replies = list(f.ada(), "REPLIES");
        assertThat(links(replies))
                .containsExactly(
                        f.adaThread().threadNumber() + "#2", f.adaReply().threadNumber() + "#1");
        assertThat(replies.get("items").get(0).get("kind").asText()).isEqualTo("REPLY");
        assertThat(replies.get("items").get(0).get("threadTitle").asText()).isEqualTo("An activity thread");
        assertThat(replies.get("items").get(0).get("excerpt").asText()).isEqualTo("A reply 2");

        var accepted = list(f.ada(), "ACCEPTED");
        assertThat(links(accepted)).containsExactly(f.adaReply().threadNumber() + "#1");
        assertThat(accepted.get("total").asLong()).isEqualTo(1);

        var reacted = list(f.ada(), "REACTED");
        assertThat(links(reacted))
                .containsExactly(
                        f.adaThread().threadNumber() + "#2",
                        String.valueOf(f.adaThread().threadNumber()),
                        f.adaReply().threadNumber() + "#1");
        assertThat(reacted.get("items").get(0).get("reactionCount").asLong()).isEqualTo(3);
        assertThat(reacted.get("total").asLong()).isEqualTo(3);
    }

    @Test
    void listMemberForumActivity_withAModeratorToken_stillLeavesOutHiddenPosts() throws Exception {
        var f = plantFixture();
        var moderator = "Bearer " + new TestTokens(issuer).of(f.cat(), true, true, Role.MODERATOR);

        var page = read(getAs(MEMBERS + handle(f.ada()) + "/activity?kind=THREADS", moderator)
                .andExpect(status().isOk()));

        assertThat(links(page)).containsExactly(String.valueOf(f.adaThread().threadNumber()));
    }

    @Test
    void listMemberForumActivity_secondPageAndEmptyList_answerTheirItemsAndTotal() throws Exception {
        var f = plantFixture();
        var later = thread(f.ada(), "VISIBLE", false);

        getAs(MEMBERS + handle(f.ada()) + "/activity?kind=THREADS&page=1&size=1", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(
                        jsonPath("$.items[0].threadNumber").value(f.adaThread().threadNumber()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.total").value(2));
        assertThat(later.threadNumber()).isGreaterThan(f.adaThread().threadNumber());
        getAs(MEMBERS + handle(f.cat()) + "/activity?kind=ACCEPTED", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void listMemberForumActivity_unknownKindOrSizeOverTheCap_isAValidationError() throws Exception {
        var ada = account("ada");
        for (var query : List.of("kind=LIKES", "size=51", "size=0", "page=-1")) {
            getAs(MEMBERS + handle(ada) + "/activity?" + query, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void listMemberForumActivity_unknownHandle_isNotFound() throws Exception {
        getAs(MEMBERS + "nobody" + UUID.randomUUID().toString().substring(0, 8) + "/activity", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
