package com.edgefromzero.app.seo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CMS-11 against PostgreSQL (skipped without Docker): {@code /sitemap.xml} with one row of every state, where only the
 * published and visible ones appear with their {@code lastmod}; the {@code 301} of {@code /sitemap-index.xml}; and
 * {@code /robots.txt} of the test context, which runs as the beta ({@code SITE_BETA} unset). Rows carry this test's own
 * suffix, and every assertion looks at them only.
 */
@SpringBootTest(properties = "management.server.port=")
@AutoConfigureMockMvc
class SitemapIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Value("${platform.public-url}")
    private String publicUrl;

    private String tag;
    private Instant now;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    private String base() {
        return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    private Instant ago(Duration duration) {
        return now.minus(duration);
    }

    private static Timestamp ts(@Nullable Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private UUID post(String name, String status, @Nullable Instant publishedAt, @Nullable Instant editedAt) {
        var id = UUID.randomUUID();
        var everPublished = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at,"
                        + " updated_content_at, slug_frozen, scheduled_at) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?,"
                        + " 'article', '<p>Words</p>', 'Words', ?, ?, ?, ?, ?, ?)",
                id,
                ts(now),
                ts(now),
                name + "-" + tag,
                "Sitemap " + name,
                EXCERPT,
                status,
                ts(publishedAt),
                everPublished ? ts(publishedAt == null ? ago(Duration.ofDays(30)) : publishedAt) : null,
                ts(editedAt),
                everPublished,
                "SCHEDULED".equals(status) ? ts(now.plus(Duration.ofDays(1))) : null);
        return id;
    }

    private UUID series(String name, Instant createdAt) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.series (id, created_at, updated_at, created_by, updated_by, slug, title,"
                        + " description, status) VALUES (?, ?, ?, 'it', 'it', ?, 'A series', 'About it', 'ongoing')",
                id,
                ts(createdAt),
                ts(createdAt),
                name + "-" + tag);
        return id;
    }

    private void lesson(UUID seriesId, UUID postId, int position) {
        jdbc.update(
                "INSERT INTO content.series_lessons (series_id, post_id, position, created_at) VALUES (?, ?, ?, ?)",
                seriesId,
                postId,
                position,
                ts(now));
    }

    private void topic(String name, UUID... postIds) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                id,
                ts(now),
                ts(now),
                name + "-" + tag,
                "Topic " + tag);
        for (var postId : postIds) {
            jdbc.update(
                    "INSERT INTO content.post_topics (post_id, topic_id, created_at) VALUES (?, ?, ?)",
                    postId,
                    id,
                    ts(now));
        }
    }

    private UUID category(String name, Instant updatedAt) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, slug, name, colour)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?, '#336699')",
                id,
                ts(updatedAt),
                ts(updatedAt),
                name + "-" + tag,
                "Sitemap " + tag);
        return id;
    }

    private long thread(UUID categoryId, String status, boolean deleted, Instant lastReplyAt) {
        var number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, last_reply_at,"
                        + " deleted_at) VALUES (?, ?, ?, 'it', 'it', ?, ?, ?, ?, 'How do I size a position?',"
                        + " '<p>x</p>', 'x', ?, ?, ?)",
                UUID.randomUUID(),
                ts(ago(Duration.ofDays(5))),
                ts(now),
                number,
                "sitemap-" + tag,
                categoryId,
                UUID.randomUUID(),
                status,
                ts(lastReplyAt),
                deleted ? ts(now) : null);
        return number;
    }

    private String url(String path, Instant lastmod) {
        return "<url><loc>" + base() + path + "</loc><lastmod>" + lastmod + "</lastmod></url>";
    }

    private String sitemap() throws Exception {
        return mvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/xml;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "public, max-age=600"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void viewSitemap_postsOfEveryState_listsThePublishedOnesOnly() throws Exception {
        var edited = ago(Duration.ofDays(1));
        var published = ago(Duration.ofDays(3));
        post("edited", "PUBLISHED", ago(Duration.ofDays(5)), edited);
        post("plain", "PUBLISHED", published, null);
        post("draft", "DRAFT", null, null);
        post("review", "IN_REVIEW", null, null);
        post("scheduled", "SCHEDULED", null, null);
        post("unpublished", "UNPUBLISHED", null, null);

        var xml = sitemap();

        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(xml).contains("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">");
        assertThat(xml).contains("<url><loc>" + base() + "/</loc>", "<url><loc>" + base() + "/forum</loc>");
        assertThat(xml)
                .contains(url("/posts/edited-" + tag + "/", edited), url("/posts/plain-" + tag + "/", published));
        assertThat(xml)
                .doesNotContain(
                        "draft-" + tag, "review-" + tag, "scheduled-" + tag, "unpublished-" + tag, "/search/", "/api");
    }

    @Test
    void viewSitemap_seriesAndTopics_listEverySeriesAndTopicsWithAPublishedPost() throws Exception {
        var published = ago(Duration.ofDays(2));
        var postId = post("lesson", "PUBLISHED", published, null);
        var draftId = post("draft-lesson", "DRAFT", null, null);
        var withLessons = series("with-lessons", ago(Duration.ofDays(20)));
        lesson(withLessons, postId, 1);
        lesson(withLessons, draftId, 2);
        var emptyCreated = ago(Duration.ofDays(10));
        series("empty", emptyCreated);
        topic("listed", postId, draftId);
        topic("drafts-only", draftId);

        var xml = sitemap();

        assertThat(xml)
                .contains(
                        url("/series/with-lessons-" + tag + "/", published),
                        url("/series/empty-" + tag + "/", emptyCreated),
                        url("/topics/listed-" + tag + "/", published));
        assertThat(xml).doesNotContain("drafts-only-" + tag, "draft-lesson-" + tag);
    }

    @Test
    void viewSitemap_threadsOfEveryState_listsTheVisibleOnesAndTheirCategory() throws Exception {
        var categoryUpdated = ago(Duration.ofDays(9));
        var categoryId = category("busy", categoryUpdated);
        var visibleActivity = ago(Duration.ofHours(2));
        var visible = thread(categoryId, "VISIBLE", false, visibleActivity);
        var hidden = thread(categoryId, "HIDDEN", false, ago(Duration.ofHours(1)));
        var pending = thread(categoryId, "PENDING_APPROVAL", false, ago(Duration.ofHours(1)));
        var deleted = thread(categoryId, "VISIBLE", true, ago(Duration.ofHours(1)));
        category("quiet", categoryUpdated);

        var xml = sitemap();

        assertThat(xml)
                .contains(
                        url("/forum/t/" + visible + "/sitemap-" + tag, visibleActivity),
                        url("/forum/c/busy-" + tag, visibleActivity),
                        url("/forum/c/quiet-" + tag, categoryUpdated));
        for (var number : new long[] {hidden, pending, deleted}) {
            assertThat(xml).doesNotContain("/forum/t/" + number + "/");
        }
    }

    @Test
    void viewSitemap_head_answersOk() throws Exception {
        mvc.perform(head("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/xml;charset=UTF-8"));
    }

    @Test
    void viewSitemapIndexRedirect_always_movesToTheSitemapForGood() throws Exception {
        mvc.perform(get("/sitemap-index.xml"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string(HttpHeaders.LOCATION, base() + "/sitemap.xml"));
    }

    @Test
    void viewRobots_betaContext_disallowsEverythingWithoutAToken() throws Exception {
        mvc.perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/plain;charset=UTF-8"))
                .andExpect(content().string("User-agent: *\nDisallow: /\n"));
    }
}
