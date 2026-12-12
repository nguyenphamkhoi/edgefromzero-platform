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
 * MIG-03 against PostgreSQL (skipped without Docker): the head tags of every list and site page of the old sitemap
 * (ADR 0034), with the test template {@code src/test/resources/seo/index.html}. Series, Lessons and Topics carry this
 * test's own Slug suffix; the Site pages are the seeded rows, read back for their titles.
 */
@SpringBootTest(properties = "management.server.port=")
@AutoConfigureMockMvc
class HeadTagPagesIT extends PostgresTestBase {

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

    private UUID post(String name, String status) {
        var id = UUID.randomUUID();
        var published = "PUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, 'Lesson', ?, 'article', '<p>b</p>', 'b',"
                        + " ?, ?, ?, ?)",
                id,
                now,
                now,
                name + "-" + tag,
                EXCERPT,
                status,
                published ? now : null,
                published ? now : null,
                published);
        return id;
    }

    private String series(String name, String title, String description, String lessonStatus) {
        var id = UUID.randomUUID();
        var slug = name + "-" + tag;
        jdbc.update(
                "INSERT INTO content.series (id, created_at, updated_at, created_by, updated_by, slug, title,"
                        + " description, status) VALUES (?, ?, ?, 'it', 'it', ?, ?, ?, 'ongoing')",
                id,
                now,
                now,
                slug,
                title,
                description);
        jdbc.update(
                "INSERT INTO content.series_lessons (series_id, post_id, position, created_at) VALUES (?, ?, 1, ?)",
                id,
                post(name + "-lesson", lessonStatus),
                now);
        return slug;
    }

    private String topic(String name, String topicName) {
        var slug = name + "-" + tag;
        jdbc.update(
                "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                slug,
                topicName);
        return slug;
    }

    private ResultActions crawl(String path) throws Exception {
        return mvc.perform(get(path).accept("text/html"));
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
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"))
                .andExpect(content().string(shell));
    }

    /** Every tag of ADR 0034 for a page with the default image and {@code og:type} website. */
    private void assertTags(String html, String title, String documentTitle, String description, String path) {
        assertThat(html)
                .contains("<title>" + documentTitle + "</title>")
                .contains("<meta name=\"description\" content=\"" + description + "\" />")
                .contains("<meta property=\"og:title\" content=\"" + title + "\" />")
                .contains("<meta property=\"og:description\" content=\"" + description + "\" />")
                .contains("<meta property=\"og:image\" content=\"" + base() + "/og-default.png\" />")
                .contains("<meta property=\"og:url\" content=\"" + base() + path + "\" />")
                .contains("<meta property=\"og:type\" content=\"website\" />")
                .contains("<meta name=\"twitter:card\" content=\"summary_large_image\" />")
                .contains("<link rel=\"canonical\" href=\"" + base() + path + "\" />")
                .doesNotContain("og:image:alt");
        assertThat(html).startsWith(shell.substring(0, shell.indexOf("<title>")));
        assertThat(html).endsWith(shell.substring(shell.indexOf("</head>")));
    }

    @Test
    void renderHomePreviewPage_siteDescriptionSet_isTheSiteNameAndItsDescription() throws Exception {
        new SiteSettingRows(jdbc, siteSettingsCache).set("site.description", "\"Build a trading system.\"");

        assertTags(okPage("/"), "EdgeFromZero", "EdgeFromZero", "Build a trading system.", "/");
    }

    @Test
    void renderHomePreviewPage_noDescription_fallsBackToTheTaglineThenTheSiteName() throws Exception {
        assertThat(okPage("/")).contains("<meta name=\"description\" content=\"EdgeFromZero\" />");

        new SiteSettingRows(jdbc, siteSettingsCache).set("site.tagline", "\"From zero to an edge\"");

        assertThat(okPage("/")).contains("<meta name=\"description\" content=\"From zero to an edge\" />");
    }

    @Test
    void renderPostListPreviewPage_answersItsTextsAndTheBareFormTheSame() throws Exception {
        var html = okPage("/posts/");

        assertTags(html, "All posts", "All posts · EdgeFromZero", "All posts on EdgeFromZero.", "/posts/");
        assertThat(okPage("/posts")).isEqualTo(html);
    }

    @Test
    void fixedPages_eachAnswerTheirTitleDescriptionAndCanonicalPath() throws Exception {
        assertTags(
                okPage("/gotchas/"),
                "Gotchas",
                "Gotchas · EdgeFromZero",
                "Error messages explained, one per post.",
                "/gotchas/");
        assertTags(
                okPage("/subscribe/"),
                "Subscribe to the newsletter",
                "Subscribe to the newsletter · EdgeFromZero",
                PageTexts.SUBSCRIBE_DESCRIPTION,
                "/subscribe/");
        assertTags(okPage("/search/"), "Search", "Search · EdgeFromZero", PageTexts.SEARCH_DESCRIPTION, "/search/");
        assertTags(okPage("/forum"), "Forum", "Forum · EdgeFromZero", PageTexts.FORUM_DESCRIPTION, "/forum");
    }

    /** The servlet container drops a HEAD response's body; MockMvc keeps it, so only the head is checked here. */
    @Test
    void renderGotchasPreviewPage_head_answers200() throws Exception {
        mvc.perform(head("/gotchas/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache"));
    }

    @Test
    void renderSeriesPreviewPage_publishedLesson_writesTheSeriesTitleAndDescription() throws Exception {
        var slug = series("start", "Start here", "The first  steps,\n in order.", "PUBLISHED");

        var html = okPage("/series/" + slug + "/");

        assertTags(
                html, "Start here", "Start here · EdgeFromZero", "The first steps, in order.", "/series/" + slug + "/");
        assertThat(okPage("/series/" + slug)).isEqualTo(html);
    }

    @Test
    void renderSeriesPreviewPage_emptyDescription_usesTheSiteDescription() throws Exception {
        new SiteSettingRows(jdbc, siteSettingsCache).set("site.description", "\"Build a trading system.\"");
        var slug = series("bare", "Bare", "", "PUBLISHED");

        assertThat(okPage("/series/" + slug + "/"))
                .contains("<meta name=\"description\" content=\"Build a trading system.\" />");
    }

    @Test
    void renderSeriesPreviewPage_markupInTitleAndDescription_isEscaped() throws Exception {
        var slug = series("evil", "<script>alert(1)</script>", "A & \"B\"", "PUBLISHED");

        var html = okPage("/series/" + slug + "/");

        assertThat(html).doesNotContain("<script>alert");
        assertThat(html)
                .contains("<title>&lt;script&gt;alert(1)&lt;/script&gt; · EdgeFromZero</title>")
                .contains("<meta name=\"description\" content=\"A &amp; &quot;B&quot;\" />");
    }

    @Test
    void renderSeriesPreviewPage_draftOnlyUnknownOrInvalidSlug_isThePlainShellWith404() throws Exception {
        expectShell("/series/" + series("drafts", "Drafts", "x", "DRAFT") + "/");
        expectShell("/series/unknown-" + tag + "/");
        expectShell("/series/Not_A.Slug/");
    }

    @Test
    void renderTopicPreviewPage_storedTopic_writesTopicTitleAndDescription() throws Exception {
        var slug = topic("risk", "Risk & <Sizing>");

        var html = okPage("/topics/" + slug + "/");

        assertTags(
                html,
                "Topic: Risk &amp; &lt;Sizing&gt;",
                "Topic: Risk &amp; &lt;Sizing&gt; · EdgeFromZero",
                "Posts about Risk &amp; &lt;Sizing&gt;.",
                "/topics/" + slug + "/");
        assertThat(okPage("/topics/" + slug)).isEqualTo(html);
    }

    @Test
    void renderTopicPreviewPage_unknownOrInvalidSlug_isThePlainShellWith404() throws Exception {
        expectShell("/topics/unknown-" + tag + "/");
        expectShell("/topics/Not_A.Slug/");
    }

    @Test
    void sitePages_answerTheirStoredTitleAsTitleAndDescription() throws Exception {
        for (var slug : new String[] {"about", "privacy", "terms"}) {
            var title = jdbc.queryForObject("SELECT title FROM content.site_pages WHERE slug = ?", String.class, slug);
            var escaped = OpenGraphTags.escape(title);

            var html = okPage("/" + slug + "/");

            assertTags(html, escaped, escaped + " · EdgeFromZero", escaped, "/" + slug + "/");
            assertThat(okPage("/" + slug)).isEqualTo(html);
        }
    }
}
