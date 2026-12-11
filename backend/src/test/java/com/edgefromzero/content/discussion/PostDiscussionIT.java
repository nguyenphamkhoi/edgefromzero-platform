package com.edgefromzero.content.discussion;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.forum.discussion.infrastructure.PostDiscussionSubscriber;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CMS-08 slice A against PostgreSQL (skipped without Docker): {@code GET /api/v1/public/posts/{slug}/discussion}
 * ({@code viewPostDiscussion}) with no thread yet, the three latest of five Replies (hidden and deleted ones left out,
 * a deleted account without author), the locked flag, a hidden thread, and {@code 404} for an unknown, Draft or old
 * Slug. The thread is made by the forum's own subscriber, as in production.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostDiscussionIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private InProcessEvents events;

    @Autowired
    private Clock clock;

    private String tag;
    private UUID member;
    private String handle;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        member = UUID.randomUUID();
        handle = "m" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Ada Reader', 'ACTIVE', ?, 0)",
                member,
                now,
                now,
                handle + "@example.com",
                handle,
                now);
    }

    // --- fixtures

    private UUID post(String slug, String status) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var published = "PUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at, slug_frozen)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?, 'article', '<p>Body</p>', 'Body', ?, ?, ?, ?)",
                id,
                now,
                now,
                slug,
                "Position sizing " + tag,
                "Why the stop distance, not the conviction, decides how many shares a trade gets.",
                status,
                published ? now : null,
                published ? now : null,
                published);
        return id;
    }

    /** The Post's Discussion thread, made by {@code forum.post-discussion}; its number. */
    private long discussion(UUID postId, String slug) {
        JsonNode payload = mapper.valueToTree(Map.of("postId", postId, "slug", slug, "firstPublication", true));
        events.deliverTo(
                PostDiscussionSubscriber.NAME,
                new EventEnvelope(UUID.randomUUID(), "content.post.published", 1, clock.instant(), "content", payload));
        return jdbc.queryForObject("SELECT number FROM forum.threads WHERE post_id = ?", Long.class, postId);
    }

    private void reply(long thread, int number, UUID author, String status, boolean deleted, String text) {
        var at = Timestamp.from(clock.instant().plus(Duration.ofMinutes(number)));
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " thread_id, number, author_id, body_html, body_text, status) SELECT ?, ?, ?, 'it', 'it', 0,"
                        + " ?, id, ?, ?, ?, ?, ? FROM forum.threads WHERE number = ?",
                UUID.randomUUID(),
                at,
                at,
                deleted ? at : null,
                number,
                author,
                deleted ? "" : "<p>" + text + "</p>",
                deleted ? "" : text,
                status,
                thread);
    }

    private String path(String slug) {
        return "/api/v1/public/posts/" + slug + "/discussion";
    }

    // --- GET /api/v1/public/posts/{slug}/discussion

    @Test
    void viewPostDiscussion_noThreadYet_answersNullThread() throws Exception {
        post("sizing-" + tag, "PUBLISHED");

        mvc.perform(get(path("sizing-" + tag)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60"))
                .andExpect(jsonPath("$.thread").value(nullValue()));
    }

    @Test
    void viewPostDiscussion_threeLatestOfFiveVisibleReplies_oldestFirst() throws Exception {
        var postId = post("sizing-" + tag, "PUBLISHED");
        var thread = discussion(postId, "sizing-" + tag);
        var gone = UUID.randomUUID();
        for (var n = 1; n <= 4; n++) {
            reply(thread, n, member, "VISIBLE", false, "Reply " + n + " " + "x".repeat(250));
        }
        reply(thread, 5, gone, "VISIBLE", false, "Reply 5 from a deleted account");
        reply(thread, 6, member, "HIDDEN", false, "Hidden reply");
        reply(thread, 7, member, "PENDING_APPROVAL", false, "Pending reply");
        reply(thread, 8, member, "VISIBLE", true, null);
        jdbc.update("UPDATE forum.threads SET reply_count = 5 WHERE number = ?", thread);

        mvc.perform(get(path("sizing-" + tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thread.number").value(thread))
                .andExpect(jsonPath("$.thread.slug").value("position-sizing-" + tag))
                .andExpect(jsonPath("$.thread.url").value("/forum/t/" + thread + "/position-sizing-" + tag))
                .andExpect(jsonPath("$.thread.replyCount").value(5))
                .andExpect(jsonPath("$.thread.locked").value(false))
                .andExpect(jsonPath("$.thread.latestReplies", hasSize(3)))
                .andExpect(jsonPath("$.thread.latestReplies[0].number").value(3))
                .andExpect(jsonPath("$.thread.latestReplies[0].author.handle").value(handle))
                .andExpect(
                        jsonPath("$.thread.latestReplies[0].author.displayName").value("Ada Reader"))
                .andExpect(jsonPath("$.thread.latestReplies[0].excerpt")
                        .value(("Reply 3 " + "x".repeat(250)).substring(0, 200)))
                .andExpect(jsonPath("$.thread.latestReplies[1].number").value(4))
                .andExpect(jsonPath("$.thread.latestReplies[2].number").value(5))
                .andExpect(jsonPath("$.thread.latestReplies[2].author").value(nullValue()))
                .andExpect(jsonPath("$.thread.latestReplies[2].excerpt").value("Reply 5 from a deleted account"));
    }

    @Test
    void viewPostDiscussion_lockedThread_showsTheLockedFlag() throws Exception {
        var postId = post("sizing-" + tag, "PUBLISHED");
        var thread = discussion(postId, "sizing-" + tag);
        jdbc.update("UPDATE forum.threads SET locked = TRUE WHERE number = ?", thread);

        mvc.perform(get(path("sizing-" + tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thread.locked").value(true))
                .andExpect(jsonPath("$.thread.latestReplies", hasSize(0)));
    }

    @Test
    void viewPostDiscussion_hiddenThread_answersNullThread() throws Exception {
        var postId = post("sizing-" + tag, "PUBLISHED");
        var thread = discussion(postId, "sizing-" + tag);
        jdbc.update("UPDATE forum.threads SET status = 'HIDDEN' WHERE number = ?", thread);

        mvc.perform(get(path("sizing-" + tag)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.thread").value(nullValue()));
    }

    @Test
    void viewPostDiscussion_draftUnknownOrOldSlug_isNotFound() throws Exception {
        post("draft-" + tag, "DRAFT");
        post("sizing-" + tag, "PUBLISHED");
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO content.redirects (id, created_at, updated_at, created_by, updated_by, from_path, to_path)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                "/posts/old-" + tag + "/",
                "/posts/sizing-" + tag + "/");

        for (var slug : new String[] {"draft-" + tag, "unknown-" + tag, "old-" + tag}) {
            mvc.perform(get(path(slug)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }

    @Test
    void viewPostDiscussion_unpublishedPost_isNotFound() throws Exception {
        var postId = post("sizing-" + tag, "PUBLISHED");
        discussion(postId, "sizing-" + tag);
        jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED' WHERE id = ?", postId);

        mvc.perform(get(path("sizing-" + tag))).andExpect(status().isNotFound());
    }
}
