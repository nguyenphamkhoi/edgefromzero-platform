package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.event.OutboxPublisher;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.content.post.application.PostRevisionStore;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.PostWorkflow;
import com.edgefromzero.content.post.application.WorkflowActor;
import com.edgefromzero.content.post.infrastructure.PublishScheduledJob;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * CMS-02 against PostgreSQL (skipped without Docker): the four workflow endpoints with their five cases, the edit rule,
 * audit entries and events in the outbox, the scheduled job, {@code PostDirectory}, the concurrent approvals, the first
 * publication and a failing revision hook.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostWorkflowIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private PostDirectory directory;

    @Autowired
    private PublishScheduledJob job;

    @Autowired
    private PostStore store;

    @Autowired
    private TopicStore topics;

    @Autowired
    private PostRevisionStore revisionStore;

    @Autowired
    private MemberDirectory members;

    @Autowired
    private AuditRecorder audit;

    @Autowired
    private OutboxPublisher outbox;

    @Autowired
    private Clock clock;

    @Autowired
    private PlatformTransactionManager transactions;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID admin;
    private UUID moderator;
    private UUID member;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        bob = account("bob", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        member = account("mem", Role.MEMBER);
    }

    private UUID account(String prefix, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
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

    private String ada() {
        return "Bearer " + tokens.of(ada, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String bob() {
        return "Bearer " + tokens.of(bob, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
    }

    private String member() {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private ObjectNode body(String title, String html) {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", html);
        body.putArray("topics").add("Risk");
        return body;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        request.header("Authorization", token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private UUID draft(String title) throws Exception {
        var response = send(post("/api/v1/posts"), ada(), body(title + " " + tag, "<p>Hello world</p>"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(mapper.readTree(response).get("id").asText());
    }

    private UUID inReview(String title) throws Exception {
        var id = draft(title);
        send(post(path(id, "submit")), ada(), null).andExpect(status().isOk());
        return id;
    }

    private UUID published(String title) throws Exception {
        var id = inReview(title);
        send(post(path(id, "approve")), admin(), null).andExpect(status().isOk());
        return id;
    }

    private static String path(UUID id, String action) {
        return "/api/v1/posts/" + id + "/" + action;
    }

    private ObjectNode publishAt(Instant at) {
        return mapper.createObjectNode().put("publishAt", at.toString());
    }

    private ObjectNode comment(String text) {
        return mapper.createObjectNode().put("comment", text);
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM content.posts WHERE id = ?", String.class, id);
    }

    private List<JsonNode> events(String type, UUID postId) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = ? AND payload->>'postId' = ?"
                        + " ORDER BY created_at, id",
                String.class,
                type,
                postId.toString());
        var nodes = new ArrayList<JsonNode>();
        for (var row : rows) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    private List<JsonNode> audits(String action, UUID postId) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = 'content.audit.recorded'"
                        + " AND payload->>'action' = ? AND payload->>'targetId' = ? ORDER BY created_at, id",
                String.class,
                action,
                postId.toString());
        var nodes = new ArrayList<JsonNode>();
        for (var row : rows) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    // --- POST /api/v1/posts/{id}/submit

    @Test
    void submitPost_ownDraft_isInReviewAndAudited() throws Exception {
        var id = draft("Submit");

        send(post(path(id, "submit")), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.version").value(1));

        var entry = audits("post.submitted", id);
        assertThat(entry).hasSize(1);
        assertThat(entry.get(0).get("actorId").asText()).isEqualTo(ada.toString());
        assertThat(entry.get(0).get("targetType").asText()).isEqualTo("post");
        assertThat(entry.get(0).get("before").get("status").asText()).isEqualTo("DRAFT");
        assertThat(entry.get(0).get("after").get("status").asText()).isEqualTo("IN_REVIEW");
        assertThat(events("content.post.published", id)).isEmpty();
    }

    @Test
    void submitPost_refusals() throws Exception {
        var id = draft("Submit refused");
        var empty = UUID.fromString(mapper.readTree(send(post("/api/v1/posts"), ada(), body("Empty " + tag, "<p></p>"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("id")
                .asText());

        send(post(path(empty, "submit")), ada(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(path(id, "submit")), bob(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(post(path(UUID.randomUUID(), "submit")), ada(), null).andExpect(status().isNotFound());
        send(post(path(id, "submit")), member(), null).andExpect(status().isForbidden());
        send(post(path(id, "submit")), moderator(), null).andExpect(status().isForbidden());
        send(post(path(id, "submit")), ada(), null).andExpect(status().isOk());
        send(post(path(id, "submit")), ada(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_TRANSITION_INVALID"));
        assertThat(statusOf(empty)).isEqualTo("DRAFT");
    }

    // --- POST /api/v1/posts/{id}/approve

    @Test
    void approvePost_now_publishesFreezesTheSlugAndWritesTheEvent() throws Exception {
        var id = inReview("Approve");

        var before = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(1);
        send(post(path(id, "approve")), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.slugFrozen").value(true))
                .andExpect(jsonPath("$.scheduledAt").isEmpty());

        var row = jdbc.queryForMap(
                "SELECT published_at, first_published_at, slug_frozen, slug FROM content.posts WHERE id = ?", id);
        var publishedAt = ((Timestamp) row.get("published_at")).toInstant();
        assertThat(publishedAt).isAfter(before);
        assertThat(row.get("first_published_at")).isEqualTo(row.get("published_at"));
        assertThat(row.get("slug_frozen")).isEqualTo(true);
        var event = events("content.post.published", id);
        assertThat(event).hasSize(1);
        assertThat(event.get(0).get("slug").asText()).isEqualTo(row.get("slug"));
        assertThat(event.get(0).get("firstPublication").asBoolean()).isTrue();
        assertThat(Instant.parse(event.get(0).get("publishedAt").asText()))
                .isCloseTo(publishedAt, within(1, ChronoUnit.MILLIS));
        var entry = audits("post.published", id);
        assertThat(entry).hasSize(1);
        assertThat(entry.get(0).get("before").get("status").asText()).isEqualTo("IN_REVIEW");
        assertThat(entry.get(0).get("after").get("status").asText()).isEqualTo("PUBLISHED");
    }

    @Test
    void approvePost_atATime_isScheduledAndNotPublic() throws Exception {
        var id = inReview("Schedule");
        var at = Instant.now().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);

        send(post(path(id, "approve")), admin(), publishAt(at))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.scheduledAt").value(at.toString()))
                .andExpect(jsonPath("$.publishedAt").isEmpty());

        assertThat(events("content.post.published", id)).isEmpty();
        assertThat(directory.findPublishedByIds(Set.of(id))).isEmpty();
        var entry = audits("post.scheduled", id);
        assertThat(entry).hasSize(1);
        assertThat(entry.get(0).get("after").get("scheduledAt").asText()).isEqualTo(at.toString());
    }

    @Test
    void approvePost_refusals() throws Exception {
        var draft = draft("Approve refused");
        var review = inReview("Approve review");

        send(post(path(review, "approve")), admin(), publishAt(Instant.now().minusSeconds(60)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(path(review, "approve")), ada(), null).andExpect(status().isForbidden());
        send(post(path(review, "approve")), moderator(), null).andExpect(status().isForbidden());
        send(post(path(UUID.randomUUID(), "approve")), admin(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(post(path(draft, "approve")), admin(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_TRANSITION_INVALID"));
        assertThat(statusOf(review)).isEqualTo("IN_REVIEW");
    }

    @Test
    void approvePost_twoConcurrentApprovals_oneSucceedsOneEvent() throws Exception {
        var id = inReview("Race");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < 2; i++) {
                calls.add(() -> {
                    start.await();
                    return send(post(path(id, "approve")), admin(), null)
                            .andReturn()
                            .getResponse()
                            .getStatus();
                });
            }
            var futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var future : futures) {
                statuses.add(future.get());
            }

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(events("content.post.published", id)).hasSize(1);
        assertThat(audits("post.published", id)).hasSize(1);
    }

    // --- POST /api/v1/posts/{id}/send-back

    @Test
    void sendBackPost_inReviewOrScheduled_isDraftWithTheCommentInTheAudit() throws Exception {
        var review = inReview("Back");
        var scheduled = inReview("Back scheduled");
        send(post(path(scheduled, "approve")), admin(), publishAt(Instant.now().plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk());

        send(post(path(review, "send-back")), admin(), comment("Tighten the intro."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        send(post(path(scheduled, "send-back")), admin(), comment("Not this week."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.scheduledAt").isEmpty());

        var entry = audits("post.sent-back", review);
        assertThat(entry).hasSize(1);
        assertThat(entry.get(0).get("after").get("comment").asText()).isEqualTo("Tighten the intro.");
        assertThat(entry.get(0).get("after").get("status").asText()).isEqualTo("DRAFT");
        assertThat(audits("post.sent-back", scheduled)
                        .get(0)
                        .get("before")
                        .get("status")
                        .asText())
                .isEqualTo("SCHEDULED");
    }

    @Test
    void sendBackPost_refusals() throws Exception {
        var draft = draft("Back refused");
        var review = inReview("Back review");

        send(post(path(review, "send-back")), admin(), comment("   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post(path(review, "send-back")), admin(), comment("x".repeat(1001)))
                .andExpect(status().isBadRequest());
        send(post(path(review, "send-back")), admin(), mapper.createObjectNode())
                .andExpect(status().isBadRequest());
        send(post(path(review, "send-back")), ada(), comment("Mine")).andExpect(status().isForbidden());
        send(post(path(UUID.randomUUID(), "send-back")), admin(), comment("Gone"))
                .andExpect(status().isNotFound());
        send(post(path(draft, "send-back")), admin(), comment("Nothing to send back"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_TRANSITION_INVALID"));
        assertThat(statusOf(review)).isEqualTo("IN_REVIEW");
    }

    // --- POST /api/v1/posts/{id}/unpublish

    @Test
    void unpublishPost_published_isUnpublishedWithItsEvent() throws Exception {
        var id = published("Unpublish");

        send(post(path(id, "unpublish")), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNPUBLISHED"));

        var event = events("content.post.unpublished", id);
        assertThat(event).hasSize(1);
        assertThat(event.get(0).size()).isEqualTo(1);
        assertThat(audits("post.unpublished", id)).hasSize(1);
        assertThat(directory.findPublishedByIds(Set.of(id))).isEmpty();
    }

    @Test
    void unpublishPost_refusals() throws Exception {
        var draft = draft("Unpublish refused");
        var live = published("Unpublish live");

        send(post(path(live, "unpublish")), ada(), null).andExpect(status().isForbidden());
        send(post(path(live, "unpublish")), moderator(), null).andExpect(status().isForbidden());
        send(post(path(UUID.randomUUID(), "unpublish")), admin(), null).andExpect(status().isNotFound());
        send(post(path(draft, "unpublish")), admin(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_TRANSITION_INVALID"));
        assertThat(statusOf(live)).isEqualTo("PUBLISHED");
    }

    // --- first publication, the edit rule

    @Test
    void publishUnpublishResubmitPublish_firstPublicationOnlyOnce() throws Exception {
        var id = published("Twice");
        var first =
                jdbc.queryForObject("SELECT first_published_at FROM content.posts WHERE id = ?", Timestamp.class, id);
        send(post(path(id, "unpublish")), admin(), null).andExpect(status().isOk());
        send(post(path(id, "submit")), ada(), null).andExpect(status().isOk());
        send(post(path(id, "approve")), admin(), null).andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
                        "SELECT first_published_at FROM content.posts WHERE id = ?", Timestamp.class, id))
                .isEqualTo(first);
        assertThat(events("content.post.published", id))
                .extracting(event -> event.get("firstPublication").asBoolean())
                .containsExactly(true, false);
    }

    @Test
    void editPost_inReview_isNotEditable_published_isLive() throws Exception {
        var id = inReview("Edit rule");

        send(
                        put("/api/v1/posts/" + id),
                        ada(),
                        body("Edit rule " + tag, "<p>New</p>").put("version", 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_EDITABLE"));
        send(post(path(id, "approve")), admin(), null).andExpect(status().isOk());
        send(
                        put("/api/v1/posts/" + id),
                        ada(),
                        body("Edit rule renamed " + tag, "<p>New</p>").put("version", 2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.slug").value("edit-rule-" + tag))
                .andExpect(jsonPath("$.updatedContentAt").isNotEmpty());

        assertThat(directory.findPublishedByIds(Set.of(id)).get(id).title()).isEqualTo("Edit rule renamed " + tag);
    }

    // --- job content.publish-scheduled

    @Test
    void publishScheduledJob_duePost_publishedOnceBySystem() throws Exception {
        var due = inReview("Due");
        var notDue = inReview("Not due");
        send(post(path(due, "approve")), admin(), publishAt(Instant.now().plus(1, ChronoUnit.HOURS)))
                .andExpect(status().isOk());
        send(post(path(notDue, "approve")), admin(), publishAt(Instant.now().plus(1, ChronoUnit.HOURS)))
                .andExpect(status().isOk());
        jdbc.update(
                "UPDATE content.posts SET scheduled_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minusSeconds(5)),
                due);

        job.publishDue();
        job.publishDue();

        assertThat(statusOf(due)).isEqualTo("PUBLISHED");
        assertThat(statusOf(notDue)).isEqualTo("SCHEDULED");
        var event = events("content.post.published", due);
        assertThat(event).hasSize(1);
        assertThat(event.get(0).get("firstPublication").asBoolean()).isTrue();
        var entry = audits("post.published", due);
        assertThat(entry).hasSize(1);
        assertThat(entry.get(0).get("actorLabel").asText()).isEqualTo("system");
        assertThat(entry.get(0).get("actorId").isNull()).isTrue();
        assertThat(entry.get(0).get("before").get("status").asText()).isEqualTo("SCHEDULED");
        assertThat(jdbc.queryForObject("SELECT scheduled_at FROM content.posts WHERE id = ?", Timestamp.class, due))
                .isNull();
    }

    // --- PostDirectory

    @Test
    void postDirectory_answersOnlyPublishedPosts() throws Exception {
        var draft = draft("Dir draft");
        var review = inReview("Dir review");
        var scheduled = inReview("Dir scheduled");
        send(post(path(scheduled, "approve")), admin(), publishAt(Instant.now().plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk());
        var live = published("Dir live");
        var gone = published("Dir gone");
        send(post(path(gone, "unpublish")), admin(), null).andExpect(status().isOk());

        var found = directory.findPublishedByIds(Set.of(draft, review, scheduled, live, gone));

        assertThat(found).containsOnlyKeys(live);
        var post = found.get(live);
        assertThat(post.slug()).isEqualTo("dir-live-" + tag);
        assertThat(post.title()).isEqualTo("Dir live " + tag);
        assertThat(post.excerpt()).isEqualTo(EXCERPT);
        assertThat(post.kind()).isEqualTo("article");
        assertThat(post.errorText()).isNull();
        assertThat(post.coverKey()).isNull();
        assertThat(post.authorId()).isEqualTo(ada);
        assertThat(post.publishedAt()).isNotNull();
        assertThat(post.updatedContentAt()).isNull();
        assertThat(directory.findPublishedBySlug("dir-live-" + tag)).contains(post);
        assertThat(directory.findPublishedBySlug("dir-draft-" + tag)).isEmpty();
        assertThat(directory.findPublishedBySlug("dir-scheduled-" + tag)).isEmpty();
        assertThat(directory.findPublishedBySlug("dir-gone-" + tag)).isEmpty();
        assertThat(directory.findPublishedByIds(Set.of())).isEmpty();
    }

    @Test
    void findPublishedBetween_onlyPublishedPostsOfThePeriod_newestFirstAndTheCount() throws Exception {
        var draft = draft("Period draft");
        var scheduled = inReview("Period scheduled");
        send(post(path(scheduled, "approve")), admin(), publishAt(Instant.now().plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isOk());
        var older = published("Period older");
        var newer = published("Period newer");
        var gone = published("Period gone");
        send(post(path(gone, "unpublish")), admin(), null).andExpect(status().isOk());
        var outside = published("Period outside");
        // A window of this test's own, far in the past, so no other test's Post falls into it.
        var start = Instant.parse("2001-01-01T00:00:00Z").plusSeconds(Math.abs(tag.hashCode() % 1_000_000) * 60L);
        for (var id : List.of(draft, scheduled, older, gone)) {
            jdbc.update(
                    "UPDATE content.posts SET published_at = ? WHERE id = ?",
                    Timestamp.from(start.plusSeconds(10)),
                    id);
        }
        jdbc.update(
                "UPDATE content.posts SET published_at = ? WHERE id = ?", Timestamp.from(start.plusSeconds(20)), newer);
        jdbc.update(
                "UPDATE content.posts SET published_at = ? WHERE id = ?",
                Timestamp.from(start.plusSeconds(30)),
                outside);

        var period = directory.findPublishedBetween(start, start.plusSeconds(20), 10);
        var first = directory.findPublishedBetween(start, start.plusSeconds(20), 1);

        assertThat(period.newest()).extracting(PostDirectory.PublishedPost::id).containsExactly(newer, older);
        assertThat(period.total()).isEqualTo(2);
        assertThat(first.newest()).extracting(PostDirectory.PublishedPost::id).containsExactly(newer);
        assertThat(first.total()).isEqualTo(2);
        assertThat(directory
                        .findPublishedBetween(start.plusSeconds(20), start.plusSeconds(25), 10)
                        .newest())
                .isEmpty();
    }

    // --- PostRevisionHook

    @Test
    void failingRevisionHook_rollsTheChangeBack() throws Exception {
        var id = draft("Hook");
        var hook = new RecordingRevisionHook();
        hook.fail = true;
        var workflow = new PostWorkflow(store, topics, members, hook, revisionStore, audit, outbox, clock);
        var inTransaction = new TransactionTemplate(transactions);

        assertThatThrownBy(() -> inTransaction.executeWithoutResult(
                        status -> workflow.submitPost(new WorkflowActor(ada, false, null), id)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(statusOf(id)).isEqualTo("DRAFT");
        assertThat(audits("post.submitted", id)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT version FROM content.posts WHERE id = ?", Long.class, id))
                .isZero();
    }
}
