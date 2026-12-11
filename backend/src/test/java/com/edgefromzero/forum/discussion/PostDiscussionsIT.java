package com.edgefromzero.forum.discussion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.discussion.infrastructure.PostDiscussionSubscriber;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * CMS-08 slice B against PostgreSQL (skipped without Docker): the subscriber {@code forum.post-discussion} creates the
 * Discussion thread once per post (replays, a second publication and a two-thread race leave one thread), makes the
 * post's author Watching, locks it on unpublish and unlocks and relinks it on republish (audited with the actor
 * {@code system}), rewrites the link on a slug change without an "edited" marker, takes a post title shorter than a
 * Member's minimum, and fails (a dead letter, not a silent skip) when the "Blog discussions" Category is missing.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostDiscussionsIT extends PostgresTestBase {

    private static final String BLOG_DISCUSSIONS = "0193b5a0-0000-7000-8000-000000000001";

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
    private TransactionTemplate transactions;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private String tag;
    private UUID author;
    private UUID reader;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        author = account("author");
        reader = account("reader");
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

    /** A Post in {@code status} by {@code authorId} (null: the Author's account is gone). */
    private UUID blogPost(String slug, String title, String status, UUID authorId) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, 'article', '<p>Body</p>', 'Body', ?,"
                        + " ?, ?, ?, ?)",
                id,
                now,
                now,
                slug,
                title,
                "How much of the account one trade may lose, & why <2 % keeps you in the game.",
                status,
                authorId,
                "PUBLISHED".equals(status) ? now : null,
                "PUBLISHED".equals(status) ? now : null,
                "PUBLISHED".equals(status));
        return id;
    }

    private UUID publishedPost(String title) {
        return blogPost("risk-" + tag, title, "PUBLISHED", author);
    }

    private void setStatus(UUID postId, String status) {
        jdbc.update("UPDATE content.posts SET status = ? WHERE id = ?", status, postId);
    }

    private void setSlug(UUID postId, String slug) {
        jdbc.update("UPDATE content.posts SET slug = ? WHERE id = ?", slug, postId);
    }

    private EventEnvelope published(UUID postId, String slug) {
        return envelope(
                "content.post.published",
                Map.of("postId", postId, "slug", slug, "firstPublication", true, "publishedAt", clock.instant()));
    }

    private EventEnvelope unpublished(UUID postId) {
        return envelope("content.post.unpublished", Map.of("postId", postId));
    }

    private EventEnvelope slugChanged(UUID postId, String oldSlug, String newSlug) {
        return envelope("content.post.slug-changed", Map.of("postId", postId, "oldSlug", oldSlug, "newSlug", newSlug));
    }

    private EventEnvelope envelope(String type, Map<String, Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, 1, clock.instant(), "content", mapper.valueToTree(payload));
    }

    private void deliver(EventEnvelope event) {
        events.deliverTo(PostDiscussionSubscriber.NAME, event);
    }

    private List<Map<String, Object>> threadsOf(UUID postId) {
        return jdbc.queryForList(
                "SELECT id, number, slug, category_id, author_id, title, first_body_html, first_body_text, status,"
                        + " locked, edited_at, version, created_by FROM forum.threads WHERE post_id = ?",
                postId);
    }

    private Map<String, Object> threadOf(UUID postId) {
        var rows = threadsOf(postId);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private List<String> levelsOf(UUID user, UUID threadId) {
        return jdbc.queryForList(
                "SELECT level FROM forum.subscriptions WHERE user_id = ? AND target_type = 'THREAD' AND target_id = ?",
                String.class,
                user,
                threadId);
    }

    private List<JsonNode> audit(UUID threadId) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'targetId' = ? ORDER BY payload ->> 'occurredAt', id",
                String.class,
                threadId.toString());
        var entries = new ArrayList<JsonNode>();
        for (var row : rows) {
            entries.add(mapper.readTree(row));
        }
        return entries;
    }

    private int reply(long number, UUID member) throws Exception {
        var body = mapper.createObjectNode().put("bodyHtml", "<p>Good point about the stop.</p>");
        var result = mvc.perform(post("/api/v1/forum/threads/" + number + "/replies")
                        .header("Authorization", "Bearer " + tokens.of(member, true, false, Role.MEMBER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString())
                .get("number")
                .asInt();
    }

    private List<String> recipientsOfReply(UUID threadId, int number) throws Exception {
        var payload = jdbc.queryForObject(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.reply.created'"
                        + " AND payload ->> 'threadId' = ? AND (payload ->> 'number')::int = ?",
                String.class,
                threadId.toString(),
                number);
        var ids = new ArrayList<String>();
        mapper.readTree(payload).get("recipientIds").forEach(id -> ids.add(id.asText()));
        return ids;
    }

    // --- content.post.published

    @Test
    void published_createsTheSystemThreadInBlogDiscussions_andTheAuthorWatches() throws Exception {
        var postId = publishedPost("Risk per trade " + tag);

        deliver(published(postId, "risk-" + tag));

        var thread = threadOf(postId);
        assertThat(thread.get("category_id")).hasToString(BLOG_DISCUSSIONS);
        assertThat(thread.get("author_id")).isNull();
        assertThat(thread.get("status")).isEqualTo("VISIBLE");
        assertThat(thread.get("locked")).isEqualTo(false);
        assertThat(thread.get("title")).isEqualTo("Risk per trade " + tag);
        assertThat(thread.get("slug")).isEqualTo("risk-per-trade-" + tag);
        assertThat(thread.get("created_by")).isEqualTo("system");
        assertThat((String) thread.get("first_body_html"))
                .startsWith(
                        "<p>How much of the account one trade may lose, &amp; why &lt;2 % keeps you in the game.</p>")
                .contains("<a href=\"/posts/risk-" + tag
                        + "/\" rel=\"noopener noreferrer nofollow ugc\">Read the post</a>");
        assertThat((String) thread.get("first_body_text")).contains("why <2 %").endsWith("Read the post");
        var threadId = (UUID) thread.get("id");
        assertThat(levelsOf(author, threadId)).containsExactly("WATCHING");

        var number = reply((Long) thread.get("number"), reader);
        assertThat(recipientsOfReply(threadId, number)).contains(author.toString());
    }

    @Test
    void published_replayAndSecondPublication_leaveOneThread_andKeepTheAuthorsLevel() {
        var postId = publishedPost("Risk per trade " + tag);
        var event = published(postId, "risk-" + tag);
        deliver(event);
        var threadId = (UUID) threadOf(postId).get("id");
        jdbc.update(
                "UPDATE forum.subscriptions SET level = 'NORMAL' WHERE user_id = ? AND target_id = ?",
                author,
                threadId);

        deliver(event);
        deliver(published(postId, "risk-" + tag));

        assertThat(threadOf(postId).get("id")).isEqualTo(threadId);
        assertThat(levelsOf(author, threadId)).containsExactly("NORMAL");
        assertThat(threadOf(postId).get("version")).isEqualTo(0L);
    }

    @Test
    void published_shortTitle_stillGetsItsThread() {
        var postId = publishedPost("Q3 review");

        deliver(published(postId, "risk-" + tag));

        assertThat(threadOf(postId).get("title")).isEqualTo("Q3 review");
        assertThat(threadOf(postId).get("slug")).isEqualTo("q3-review");
    }

    @Test
    void published_authorDeleted_getsNoWatchRow() {
        var postId = blogPost("risk-" + tag, "Risk per trade " + tag, "PUBLISHED", null);

        deliver(published(postId, "risk-" + tag));

        var threadId = (UUID) threadOf(postId).get("id");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.subscriptions WHERE target_id = ?", Integer.class, threadId))
                .isZero();
    }

    @Test
    void published_postNoLongerPublished_createsNothing() {
        var postId = blogPost("risk-" + tag, "Risk per trade " + tag, "DRAFT", author);

        deliver(published(postId, "risk-" + tag));

        assertThat(threadsOf(postId)).isEmpty();
    }

    @Test
    void published_twoDeliveriesAtOnce_leaveOneThread() throws Exception {
        var postId = publishedPost("Risk per trade " + tag);
        var first = published(postId, "risk-" + tag);
        var second = published(postId, "risk-" + tag);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> {
                start.await();
                deliver(first);
                return null;
            });
            var b = pool.submit(() -> {
                start.await();
                deliver(second);
                return null;
            });
            start.countDown();
            a.get(30, TimeUnit.SECONDS);
            b.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        var threadId = (UUID) threadOf(postId).get("id");
        assertThat(levelsOf(author, threadId)).containsExactly("WATCHING");
    }

    @Test
    void published_systemCategoryMissing_failsTheDelivery_notASilentSkip() {
        var postId = publishedPost("Risk per trade " + tag);
        var event = published(postId, "risk-" + tag);

        transactions.executeWithoutResult(status -> {
            jdbc.update("UPDATE forum.categories SET system_key = NULL WHERE system_key = 'BLOG_DISCUSSIONS'");
            assertThatThrownBy(() -> deliver(event))
                    .hasStackTraceContaining("The system category BLOG_DISCUSSIONS is missing");
            status.setRollbackOnly();
        });

        assertThat(threadsOf(postId)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.inbox_events WHERE event_id = ?", Integer.class, event.eventId()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT system_key FROM forum.categories WHERE id = ?::uuid", String.class, BLOG_DISCUSSIONS))
                .isEqualTo("BLOG_DISCUSSIONS");
    }

    // --- content.post.unpublished, then published again

    @Test
    void unpublished_locksTheThread_republished_unlocksAndRelinksIt_audited() throws Exception {
        var postId = publishedPost("Risk per trade " + tag);
        deliver(published(postId, "risk-" + tag));
        var threadId = (UUID) threadOf(postId).get("id");

        setStatus(postId, "UNPUBLISHED");
        var unpublish = unpublished(postId);
        deliver(unpublish);
        deliver(unpublish);

        assertThat(threadOf(postId).get("locked")).isEqualTo(true);
        var locked = audit(threadId);
        assertThat(locked).hasSize(1);
        assertThat(locked.get(0).get("action").asText()).isEqualTo("thread.locked");
        assertThat(locked.get(0).get("actorLabel").asText()).isEqualTo("system");
        assertThat(locked.get(0).path("actorId").asText(null)).isNull();

        setSlug(postId, "risk-moved-" + tag);
        setStatus(postId, "PUBLISHED");
        deliver(published(postId, "risk-moved-" + tag));

        var thread = threadOf(postId);
        assertThat(thread.get("id")).isEqualTo(threadId);
        assertThat(thread.get("locked")).isEqualTo(false);
        assertThat((String) thread.get("first_body_html")).contains("href=\"/posts/risk-moved-" + tag + "/\"");
        var entries = audit(threadId);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(1).get("action").asText()).isEqualTo("thread.unlocked");
        assertThat(entries.get(1).get("actorLabel").asText()).isEqualTo("system");
        assertThat(levelsOf(author, threadId)).containsExactly("WATCHING");
    }

    @Test
    void unpublished_postPublishedAgainByNow_orNoThread_changesNothing() {
        var postId = publishedPost("Risk per trade " + tag);
        deliver(unpublished(postId));
        assertThat(threadsOf(postId)).isEmpty();

        deliver(published(postId, "risk-" + tag));
        deliver(unpublished(postId));

        assertThat(threadOf(postId).get("locked")).isEqualTo(false);
    }

    // --- content.post.slug-changed

    @Test
    void slugChanged_rewritesTheLinkWithoutEditedMarker_replaysAreNoOps() {
        var postId = publishedPost("Risk per trade " + tag);
        deliver(published(postId, "risk-" + tag));
        var before = threadOf(postId);

        setSlug(postId, "risk-new-" + tag);
        var event = slugChanged(postId, "risk-" + tag, "risk-new-" + tag);
        deliver(event);

        var after = threadOf(postId);
        assertThat((String) after.get("first_body_html"))
                .contains("href=\"/posts/risk-new-" + tag + "/\"")
                .doesNotContain("href=\"/posts/risk-" + tag + "/\"");
        assertThat(after.get("first_body_text")).isEqualTo(before.get("first_body_text"));
        assertThat(after.get("edited_at")).isNull();
        assertThat(after.get("slug")).isEqualTo(before.get("slug"));
        assertThat(after.get("version")).isEqualTo(1L);

        deliver(event);
        deliver(slugChanged(postId, "risk-" + tag, "risk-new-" + tag));

        assertThat(threadOf(postId).get("version")).isEqualTo(1L);
        assertThat(threadOf(postId).get("first_body_html")).isEqualTo(after.get("first_body_html"));
    }

    @Test
    void slugChanged_beforeTheThreadExists_changesNothing() {
        var postId = publishedPost("Risk per trade " + tag);

        deliver(slugChanged(postId, "risk-" + tag, "risk-new-" + tag));

        assertThat(threadsOf(postId)).isEmpty();
    }

    @Test
    void event_withoutPostId_failsTheDelivery() {
        var event = new EventEnvelope(
                UUID.randomUUID(), "content.post.unpublished", 1, Instant.now(), "content", mapper.createObjectNode());

        assertThatThrownBy(() -> deliver(event)).hasMessageContaining("carries no postId");
    }
}
