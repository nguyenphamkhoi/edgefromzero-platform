package com.edgefromzero.app.seo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * OPS-12 against PostgreSQL (skipped without Docker): the preview pages a crawler gets for a Post and a Thread, with the
 * test template {@code src/test/resources/seo/index.html} (a copy of {@code frontend/index.html}). Rows are written as
 * the content and forum workflows leave them, each with this test's own slug suffix or Thread number.
 */
@SpringBootTest(properties = "management.server.port=")
@AutoConfigureMockMvc
class OpenGraphIT extends PostgresTestBase {

    private static final String CRAWLER = "facebookexternalhit/1.1";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final Path TEMPLATE = Path.of("src/test/resources/seo/index.html");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CachedSiteSettings siteSettingsCache;

    @Value("${platform.public-url}")
    private String publicUrl;

    private String shell;
    private String tag;
    private Timestamp now;

    @BeforeEach
    void setUp() throws Exception {
        shell = Files.readString(TEMPLATE, StandardCharsets.UTF_8);
        tag = UUID.randomUUID().toString().substring(0, 8);
        now = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    @AfterEach
    void tearDown() {
        new SiteSettingRows(jdbc, siteSettingsCache).clear();
    }

    private String base() {
        return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    private String post(String name, String status, String title, String coverKey, String coverAlt) {
        var slug = name + "-" + tag;
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at,"
                        + " slug_frozen, cover_key, cover_alt, scheduled_at) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?,"
                        + " 'article', '<p>Words</p>', 'Words', ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                slug,
                title,
                EXCERPT,
                status,
                published ? now : null,
                published ? now : null,
                published,
                coverKey,
                coverAlt,
                "SCHEDULED".equals(status) ? now : null);
        return slug;
    }

    private void redirect(String fromSlug, String toSlug) {
        jdbc.update(
                "INSERT INTO content.redirects (id, created_at, updated_at, created_by, updated_by, from_path, to_path)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                "/posts/" + fromSlug + "/",
                "/posts/" + toSlug + "/");
    }

    /** A Thread in a new Category; its number comes from the forum's sequence, so no other test has it. */
    private long thread(String slug, String status, String firstText) {
        var categoryId = UUID.randomUUID();
        var suffix = categoryId.toString().substring(0, 8);
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, slug, name, colour)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?, '#336699')",
                categoryId,
                now,
                now,
                "og-" + suffix,
                "Open Graph " + suffix);
        var number = jdbc.queryForObject("SELECT nextval('forum.thread_number_seq')", Long.class);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, number, slug,"
                        + " category_id, author_id, title, first_body_html, first_body_text, status, last_reply_at)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?, ?, ?, ?, '<p>x</p>', ?, ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                number,
                slug,
                categoryId,
                UUID.randomUUID(),
                "How do I size a position?",
                firstText,
                status,
                now);
        return number;
    }

    private ResultActions crawl(String path) throws Exception {
        return mvc.perform(get(path).header(HttpHeaders.USER_AGENT, CRAWLER).accept("text/html"));
    }

    private String okPage(String path) throws Exception {
        return crawl(path)
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private void expectShell(String path) throws Exception {
        crawl(path)
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(shell));
    }

    /** Only the head changed: everything up to the title and from {@code </head>} on is the template's. */
    private void assertRestUnchanged(String html) {
        assertThat(html).startsWith(shell.substring(0, shell.indexOf("<title>")));
        assertThat(html).endsWith(shell.substring(shell.indexOf("</head>")));
    }

    @Test
    void renderPostPreviewPage_publishedWithCover_writesEveryTag() throws Exception {
        var slug = post("covered", "PUBLISHED", "Position sizing first", "public/content/2026/0192ab.png", "Chart");

        var html = okPage("/posts/" + slug + "/");

        assertThat(html)
                .contains("<title>Position sizing first · EdgeFromZero</title>")
                .doesNotContain("<title>EdgeFromZero</title>")
                .contains("<meta name=\"description\" content=\"" + EXCERPT + "\" />")
                .contains("<meta property=\"og:title\" content=\"Position sizing first\" />")
                .contains("<meta property=\"og:description\" content=\"" + EXCERPT + "\" />")
                .contains("<meta property=\"og:image\" content=\"" + base() + "/media/content/2026/0192ab.png\" />")
                .contains("<meta property=\"og:image:alt\" content=\"Chart\" />")
                .contains("<meta property=\"og:url\" content=\"" + base() + "/posts/" + slug + "/\" />")
                .contains("<meta property=\"og:type\" content=\"article\" />")
                .contains("<meta property=\"og:site_name\" content=\"EdgeFromZero\" />")
                .contains("<meta name=\"twitter:card\" content=\"summary_large_image\" />")
                .contains("<link rel=\"canonical\" href=\"" + base() + "/posts/" + slug + "/\" />");
        assertRestUnchanged(html);
    }

    @Test
    void renderPostPreviewPage_publishedWithoutCover_usesTheDefaultImage() throws Exception {
        var slug = post("plain", "PUBLISHED", "Journal every trade", null, null);

        var html = okPage("/posts/" + slug + "/");

        assertThat(html)
                .contains("<meta property=\"og:image\" content=\"" + base() + "/og-default.png\" />")
                .doesNotContain("og:image:alt");
    }

    @Test
    void renderPostPreviewPage_bareFormWithoutSlash_answersTheSame() throws Exception {
        var slug = post("bare", "PUBLISHED", "Journal every trade", null, null);

        assertThat(okPage("/posts/" + slug)).isEqualTo(okPage("/posts/" + slug + "/"));
    }

    /** The servlet container drops a HEAD response's body; MockMvc keeps it, so only the head is checked here. */
    @Test
    void renderPostPreviewPage_head_answers200() throws Exception {
        var slug = post("head", "PUBLISHED", "Journal every trade", null, null);

        mvc.perform(head("/posts/" + slug + "/").header(HttpHeaders.USER_AGENT, CRAWLER))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
    }

    @Test
    void renderPostPreviewPage_scriptInTitleAndSiteName_isEscaped() throws Exception {
        new SiteSettingRows(jdbc, siteSettingsCache).set("site.name", "\"Edge & <Zero>\"");
        var slug = post("evil", "PUBLISHED", "<script>alert(1)</script>", null, null);

        var html = okPage("/posts/" + slug + "/");

        assertThat(html).doesNotContain("<script>alert").doesNotContain("<Zero>");
        assertThat(html)
                .contains("<title>&lt;script&gt;alert(1)&lt;/script&gt; · Edge &amp; &lt;Zero&gt;</title>")
                .contains("<meta property=\"og:title\" content=\"&lt;script&gt;alert(1)&lt;/script&gt;\" />")
                .contains("<meta property=\"og:site_name\" content=\"Edge &amp; &lt;Zero&gt;\" />");
    }

    @Test
    void renderPostPreviewPage_notPublishedOrUnknown_isThePlainShellWith404() throws Exception {
        for (var status : new String[] {"DRAFT", "IN_REVIEW", "SCHEDULED", "UNPUBLISHED"}) {
            expectShell("/posts/" + post(status.toLowerCase().replace('_', '-'), status, "Hidden", null, null) + "/");
        }
        expectShell("/posts/unknown-" + tag + "/");
        expectShell("/posts/Not_A.Slug/");
    }

    @Test
    void renderPostPreviewPage_oldSlug_movesToTheNewPath() throws Exception {
        var target = post("new", "PUBLISHED", "Journal every trade", null, null);
        redirect("old-" + tag, target);

        crawl("/posts/old-" + tag + "/")
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string(HttpHeaders.LOCATION, "/posts/" + target + "/"));
        crawl("/posts/old-" + tag)
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string(HttpHeaders.LOCATION, "/posts/" + target + "/"));
    }

    @Test
    void renderPostPreviewPage_redirectToAPostNotPublished_is404() throws Exception {
        var target = post("draft-target", "DRAFT", "Hidden", null, null);
        redirect("old-draft-" + tag, target);

        expectShell("/posts/old-draft-" + tag + "/");
    }

    @Test
    void renderThreadPreviewPage_visibleThread_writesTitleExcerptAndCanonicalUrl() throws Exception {
        var number = thread("size-a-position", "VISIBLE", "I risk\n\n  one percent.   " + "word ".repeat(40));

        var html = okPage("/forum/t/" + number + "/size-a-position");

        var description =
                ("I risk one percent. " + "word ".repeat(40)).substring(0, 159).stripTrailing() + "…";
        assertThat(html)
                .contains("<title>How do I size a position? · EdgeFromZero</title>")
                .contains("<meta name=\"description\" content=\"" + description + "\" />")
                .contains("<meta property=\"og:title\" content=\"How do I size a position?\" />")
                .contains("<meta property=\"og:image\" content=\"" + base() + "/og-default.png\" />")
                .contains("<meta property=\"og:url\" content=\"" + base() + "/forum/t/" + number
                        + "/size-a-position\" />")
                .contains("<link rel=\"canonical\" href=\"" + base() + "/forum/t/" + number + "/size-a-position\" />")
                .doesNotContain("og:image:alt");
        assertRestUnchanged(html);
    }

    @Test
    void renderThreadPreviewPage_wrongSlug_movesToTheCanonicalSlugWithoutQuery() throws Exception {
        var number = thread("size-a-position", "VISIBLE", "Text");

        crawl("/forum/t/" + number + "/old-title?page=2")
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string(HttpHeaders.LOCATION, "/forum/t/" + number + "/size-a-position"));
    }

    @Test
    void renderThreadPreviewPage_hiddenPendingDeletedOrUnknown_isThePlainShellWith404() throws Exception {
        expectShell("/forum/t/" + thread("hidden-one", "HIDDEN", "Text") + "/hidden-one");
        expectShell("/forum/t/" + thread("pending-one", "PENDING_APPROVAL", "Text") + "/pending-one");
        var deleted = thread("deleted-one", "VISIBLE", "Text");
        jdbc.update("UPDATE forum.threads SET deleted_at = ? WHERE number = ?", now, deleted);
        expectShell("/forum/t/" + deleted + "/deleted-one");
        expectShell("/forum/t/999999999999999999/nothing");
        expectShell("/forum/t/abc/nothing");
        expectShell("/forum/t/0/nothing");
        expectShell("/forum/t/99999999999999999999/nothing");
    }
}
