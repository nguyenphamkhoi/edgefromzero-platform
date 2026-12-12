package com.edgefromzero.content.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.unit.DataSize;

/**
 * MIG-01 against PostgreSQL (skipped without Docker): the fixture old site imported through both endpoints, dry run
 * first; the outcomes, the stored Posts, Topics, Lessons, images, Revisions, events and audit entries; a second run
 * {@code UNCHANGED}; the refusals of decision 10; each endpoint's five cases.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class OldSiteImportIT extends PostgresTestBase {

    private static final String SERIES = "/api/v1/admin/content/import/series";
    private static final String POSTS = "/api/v1/admin/content/import/posts";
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
    private FileStorage storage;

    @Autowired
    private PostDirectory directory;

    @Autowired
    private MultipartProperties multipart;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID admin;
    private UUID author;
    private FixtureBundle bundle;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        admin = account("imp", Role.MEMBER, Role.ADMIN);
        author = account("aut", Role.MEMBER, Role.AUTHOR);
        bundle = new FixtureBundle("t" + UUID.randomUUID().toString().substring(0, 8) + "-");
    }

    // --- the whole fixture

    @Test
    void importFixture_dryRunThenImportThenAgain_givesTheOutcomesStoresOnceAndIsUnchangedTheSecondTime()
            throws Exception {
        var dry = importSeries(admin(), true, bundle.series());
        assertThat(outcomes(dry.get("items"))).containsExactly("CREATED", "CREATED");
        assertThat(seriesId(bundle.slug("trading-basics"))).isNull();

        var dryOutcomes = importAll(true);
        assertThat(dryOutcomes)
                .containsEntry("backtesting-without-lookahead", "CREATED")
                .containsEntry("draft-post-ideas", "CREATED")
                .containsEntry("fix-module-not-found", "CREATED")
                .containsEntry("sources-and-credits", "DRAFTED")
                .containsEntry("webp-only-screenshot", "REFUSED")
                .containsEntry("what-is-an-edge", "CREATED");
        assertThat(postId("what-is-an-edge")).isNull();

        var real = importSeries(admin(), false, bundle.series());
        assertThat(outcomes(real.get("items"))).containsExactly("CREATED", "CREATED");
        assertThat(importAll(false)).isEqualTo(dryOutcomes);

        assertPublished("what-is-an-edge", "2024-01-15T00:00:00Z", "show-notes");
        assertPublished("backtesting-without-lookahead", "2024-02-01T09:00:00Z", "article");
        assertPublished("fix-module-not-found", "2024-03-05T00:00:00Z", "gotcha");
        var edge = jdbc.queryForMap(
                "SELECT youtube_id, repo_ref, body_html FROM content.posts WHERE id = ?", postId("what-is-an-edge"));
        assertThat(edge.get("youtube_id")).isEqualTo("aBcDeFgHiJk");
        assertThat(edge.get("repo_ref")).isEqualTo("lessons/01-edge");
        assertThat((String) edge.get("body_html"))
                .contains("<div data-youtube-id=\"aBcDeFgHiJk\"></div>")
                .containsPattern("<img src=\"/media/content/\\d{4}/[0-9a-f-]+\\.png\" alt=\"The equity curve");
        assertThat(jdbc.queryForObject(
                        "SELECT error_text FROM content.posts WHERE id = ?",
                        String.class,
                        postId("fix-module-not-found")))
                .isEqualTo("ModuleNotFoundError: No module named 'pandas'");

        var backtestingId = postId("backtesting-without-lookahead");
        var backtesting = jdbc.queryForMap(
                "SELECT body_html, cover_key, cover_alt, updated_content_at FROM content.posts WHERE id = ?",
                backtestingId);
        var body = (String) backtesting.get("body_html");
        assertThat(body)
                .contains("<h2>Setup</h2>")
                .contains("<pre><code class=\"language-python\">def signal(prices):\n    return prices.shift(1) &gt;")
                .contains("<div data-callout=\"note\"><p>shift before you compare.</p></div>")
                .contains("<a href=\"https://www.youtube.com/watch?v=aBcDeFgHiJk&amp;t=90s\">1:30</a>")
                .doesNotContain("Backtesting without lookahead</h1>", "_astro", "toc", "Copy", "tweet-embed");
        assertThat((String) backtesting.get("cover_key")).matches("public/content/\\d{4}/[0-9a-f-]+\\.jpg");
        assertThat(backtesting.get("cover_alt")).isEqualTo("A falling price line on a light grid");
        assertThat(((Timestamp) backtesting.get("updated_content_at")).toInstant())
                .isEqualTo(Instant.parse("2024-03-10T00:00:00Z"));
        assertThat(storage.size(new StorageKey((String) backtesting.get("cover_key"))))
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.post_images WHERE post_id = ?", Integer.class, backtestingId))
                .isEqualTo(3);
        assertThat(topicSlugs(backtestingId)).containsExactly("backtesting", "python");

        var tradingBasics = seriesId(bundle.slug("trading-basics"));
        assertThat(jdbc.queryForList(
                        "SELECT post_id FROM content.series_lessons WHERE series_id = ? ORDER BY position",
                        UUID.class,
                        tradingBasics))
                .containsExactly(postId("what-is-an-edge"), backtestingId);

        assertThat(statusOf("draft-post-ideas")).isEqualTo("DRAFT");
        assertThat(statusOf("sources-and-credits")).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject(
                        "SELECT slug_frozen FROM content.posts WHERE id = ?",
                        Boolean.class,
                        postId("sources-and-credits")))
                .isTrue();
        assertThat(events(postId("what-is-an-edge"))).singleElement().satisfies(event -> {
            assertThat(event.get("firstPublication").asBoolean()).isTrue();
            assertThat(event.get("slug").asText()).isEqualTo(bundle.slug("what-is-an-edge"));
        });
        assertThat(events(postId("draft-post-ideas"))).isEmpty();
        assertThat(audits("post.imported", backtestingId)).singleElement().satisfies(audit -> {
            assertThat(audit.get("actorId").asText()).isEqualTo(admin.toString());
            assertThat(audit.get("after").get("outcome").asText()).isEqualTo("CREATED");
        });
        assertThat(audits("series.imported", tradingBasics)).hasSize(1);
        assertThat(revisions(backtestingId)).containsExactly("IMPORT");

        // a digest of the last month lists none of the imported posts: they keep their old dates
        var now = clock.instant();
        assertThat(directory
                        .findPublishedBetween(now.minus(Duration.ofDays(31)), now, 100)
                        .newest())
                .noneMatch(post -> post.slug().startsWith(bundle.slug("")));

        // the second run changes nothing
        assertThat(outcomes(importSeries(admin(), false, bundle.series()).get("items")))
                .containsExactly("UNCHANGED", "UNCHANGED");
        var again = importAll(false);
        assertThat(again).containsEntry("webp-only-screenshot", "REFUSED");
        again.remove("webp-only-screenshot");
        assertThat(again.values()).containsOnly("UNCHANGED");
        assertThat(revisions(backtestingId)).containsExactly("IMPORT");
        assertThat(audits("post.imported", backtestingId)).hasSize(1);
        assertThat(events(postId("what-is-an-edge"))).hasSize(1);
    }

    @Test
    void importPost_webpOnlyImage_isRefusedNamingTheFile() throws Exception {
        var answer = importPost(admin(), true, bundle.post("webp-only-screenshot"), false);

        answer.andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]")
                        .value(org.hamcrest.Matchers.containsString("screenshot.webp is WEBP")));
    }

    @Test
    void importPost_dryRun_listsWarningsAndTopicsWithTheirSlugs() throws Exception {
        importSeries(admin(), false, bundle.series());

        var json = json(importPost(admin(), true, bundle.post("backtesting-without-lookahead"), false)
                .andExpect(status().isOk()));

        assertThat(json.get("outcome").asText()).isEqualTo("CREATED");
        assertThat(json.get("postId").isNull()).isTrue();
        assertThat(strings(json.get("warnings")))
                .contains(
                        "Unknown frontmatter key 'heroLayout' is ignored.", "The sanitizer removed <tweet-embed> ×1.");
        assertThat(json.get("topics").toString())
                .contains(
                        "{\"name\":\"Python\",\"slug\":\"python\"}",
                        "{\"name\":\"Backtesting\",\"slug\":\"backtesting\"}");
    }

    // --- refusals of decision 10 and the series rules

    @Test
    void importPost_unknownSeries_isRefusedOnTheRealImport_andAWarningOnADryRun() throws Exception {
        var post = bundle.post("what-is-an-edge");

        var dry = json(importPost(admin(), true, post, false));
        assertThat(dry.get("outcome").asText()).isEqualTo("CREATED");
        assertThat(dry.get("warnings").toString()).contains("is not imported yet");

        var real = json(importPost(admin(), false, post, true));
        assertThat(real.get("outcome").asText()).isEqualTo("REFUSED");
        assertThat(real.get("reasons").get(0).asText()).contains("is not imported yet");
        assertThat(postId("what-is-an-edge")).isNull();
    }

    @Test
    void importPost_editedOnThePlatform_isRefused() throws Exception {
        var post = bundle.post("fix-module-not-found");
        importSeries(admin(), false, bundle.series());
        importPost(admin(), false, post, true).andExpect(jsonPath("$.outcome").value("CREATED"));
        jdbc.update("UPDATE content.posts SET title = 'Edited here' WHERE id = ?", postId("fix-module-not-found"));

        var changed = post.withHtml(post.html().replace("first.</p>", "first, then reinstall.</p>"));
        importPost(admin(), false, changed, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(
                        jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("edited on the platform")));
    }

    @Test
    void importPost_changedSource_isUpdated_andADraftNowPublishedIsPublishedWithTheEvent() throws Exception {
        var draft = bundle.post("draft-post-ideas");
        importPost(admin(), false, draft, true).andExpect(jsonPath("$.outcome").value("CREATED"));
        var id = postId("draft-post-ideas");
        assertThat(statusOf("draft-post-ideas")).isEqualTo("DRAFT");

        var published = draft.withFrontmatter(draft.frontmatter().replace("draft: true\n", ""));
        importPost(admin(), false, published, true)
                .andExpect(jsonPath("$.outcome").value("UPDATED"));

        assertThat(statusOf("draft-post-ideas")).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("SELECT published_at FROM content.posts WHERE id = ?", Timestamp.class, id)
                        .toInstant())
                .isEqualTo(Instant.parse("2024-04-01T00:00:00Z"));
        assertThat(events(id))
                .singleElement()
                .satisfies(event ->
                        assertThat(event.get("firstPublication").asBoolean()).isTrue());
        assertThat(revisions(id)).containsExactly("IMPORT", "IMPORT");
        assertThat(audits("post.imported", id)).hasSize(2);

        // published here, a draft in the source again: refused, never unpublished
        importPost(admin(), false, draft, true)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("never unpublishes")));
        assertThat(statusOf("draft-post-ideas")).isEqualTo("PUBLISHED");
    }

    @Test
    void importPost_slugOfAPlatformPostOrOfARedirect_isRefused() throws Exception {
        var post = bundle.post("fix-module-not-found");
        var platformPost = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, slug, title, excerpt,"
                        + " kind, body_html, body_text, author_id) VALUES (?, ?, ?, 'it', 'it', ?, 'Mine', ?,"
                        + " 'article', '', '', ?)",
                platformPost,
                now,
                now,
                post.slug(),
                EXCERPT,
                admin);
        importSeries(admin(), false, bundle.series());
        importPost(admin(), true, post, false)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(
                        jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("made on the platform")));

        var other = bundle.post("what-is-an-edge");
        jdbc.update(
                "INSERT INTO content.redirects (id, created_at, updated_at, created_by, updated_by, from_path, to_path,"
                        + " hits) VALUES (?, ?, ?, 'it', 'it', ?, ?, 0)",
                UUID.randomUUID(),
                now,
                now,
                "/posts/" + other.slug() + "/",
                "/posts/" + post.slug() + "/");
        importPost(admin(), true, other, false)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("redirect")));
    }

    @Test
    void importPost_lessonPlaces_followSeriesPosition_andAReimportReorders() throws Exception {
        importSeries(admin(), false, bundle.series());
        var first = bundle.post("what-is-an-edge");
        var second = bundle.post("backtesting-without-lookahead");
        importPost(admin(), false, second, true);
        importPost(admin(), false, first, true);
        var seriesId = seriesId(bundle.slug("trading-basics"));
        assertThat(lessons(seriesId))
                .containsExactly(postId("what-is-an-edge"), postId("backtesting-without-lookahead"));

        importPost(
                        admin(),
                        false,
                        first.withFrontmatter(first.frontmatter().replace("seriesPosition: 1", "seriesPosition: 3")),
                        true)
                .andExpect(jsonPath("$.outcome").value("UPDATED"));
        assertThat(lessons(seriesId))
                .containsExactly(postId("backtesting-without-lookahead"), postId("what-is-an-edge"));

        importPost(
                        admin(),
                        false,
                        first.withFrontmatter(first.frontmatter()
                                .replaceAll("series: \\S+\\n", "")
                                .replace("seriesPosition: 1\n", "")),
                        true)
                .andExpect(jsonPath("$.outcome").value("UPDATED"));
        assertThat(lessons(seriesId)).containsExactly(postId("backtesting-without-lookahead"));
    }

    // --- the five cases of each endpoint

    @Test
    void importOldSiteSeries_changedFileIsUpdated_brokenFieldIsRefused() throws Exception {
        importSeries(admin(), false, bundle.series());
        var slug = bundle.slug("trading-basics");
        var changed = List.of(
                new FixtureBundle.Series(slug, "title: Trading basics, revised\nstatus: completed\n"),
                new FixtureBundle.Series(bundle.slug("broken"), "title: \"\"\n"));

        var items = importSeries(admin(), false, changed).get("items");

        assertThat(outcomes(items)).containsExactly("UPDATED", "REFUSED");
        assertThat(items.get(1).get("reasons").get(0).asText()).contains("title");
        assertThat(jdbc.queryForObject("SELECT status FROM content.series WHERE slug = ?", String.class, slug))
                .isEqualTo("completed");
        assertThat(audits("series.imported", seriesId(slug))).hasSize(2);
    }

    @Test
    void importOldSiteSeries_malformed_isValidationFailed() throws Exception {
        mvc.perform(post(SERIES)
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dryRun\": true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var many = new ArrayList<FixtureBundle.Series>();
        for (int i = 0; i <= 200; i++) {
            many.add(new FixtureBundle.Series("s" + i, "title: S\n"));
        }
        mvc.perform(post(SERIES)
                        .header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(seriesBody(true, many)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void importOldSiteSeries_authorOrTokenWithoutTotp_isForbidden() throws Exception {
        for (var token : List.of(authorToken(), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))) {
            mvc.perform(post(SERIES)
                            .header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(seriesBody(false, bundle.series())))
                    .andExpect(status().isForbidden());
        }
        assertThat(seriesId(bundle.slug("trading-basics"))).isNull();
    }

    @Test
    void importOldSitePost_malformedPart_isValidationFailed() throws Exception {
        mvc.perform(multipart(POSTS)
                        .file(new MockMultipartFile(
                                "post", "", "application/json", "{not json".getBytes(StandardCharsets.UTF_8)))
                        .param("dryRun", "true")
                        .header("Authorization", admin()))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(POSTS)
                        .file(new MockMultipartFile(
                                "post", "", "application/json", "{\"slug\": \"x\"}".getBytes(StandardCharsets.UTF_8)))
                        .param("dryRun", "true")
                        .header("Authorization", admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(multipart(POSTS).param("dryRun", "true").header("Authorization", admin()))
                .andExpect(status().isBadRequest());
        var part = mapper.writeValueAsBytes(bundle.post("what-is-an-edge").json());
        mvc.perform(multipart(POSTS)
                        .file(new MockMultipartFile("post", "", "application/json", part))
                        .header("Authorization", admin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void importOldSitePost_authorOrTokenWithoutTotp_isForbidden() throws Exception {
        importPost(authorToken(), true, bundle.post("what-is-an-edge"), false).andExpect(status().isForbidden());
        importPost(
                        "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN),
                        false,
                        bundle.post("what-is-an-edge"),
                        true)
                .andExpect(status().isForbidden());
        importPost(null, true, bundle.post("what-is-an-edge"), false).andExpect(status().isUnauthorized());
    }

    @Test
    void importOldSitePost_missingOrForgedImageFile_isRefusedAndNothingIsStored() throws Exception {
        importSeries(admin(), false, bundle.series());
        var post = bundle.post("what-is-an-edge");

        importPost(admin(), false, post, false)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]").value("image edge-curve.png is missing from the request."));
        var request = multipart(POSTS)
                .file(new MockMultipartFile("post", "", "application/json", mapper.writeValueAsBytes(post.json())))
                .file(new MockMultipartFile("images", "edge-curve.png", "image/png", new byte[] {1, 2, 3}))
                .param("dryRun", "false")
                .header("Authorization", admin());
        mvc.perform(request)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]").value("image edge-curve.png does not match its sha256."));
        var bytes = "not a png".getBytes(StandardCharsets.UTF_8);
        var forged = FixtureBundle.image("edge-curve.png", "edge-curve.png", bytes);
        var forgedPost = new FixtureBundle.Post(post.slug(), post.frontmatter(), post.html(), List.of(forged));
        importPost(admin(), false, forgedPost, true)
                .andExpect(jsonPath("$.outcome").value("REFUSED"))
                .andExpect(jsonPath("$.reasons[0]").value(org.hamcrest.Matchers.containsString("cannot be imported")));
        assertThat(postId("what-is-an-edge")).isNull();
    }

    @Test
    void multipartLimits_requestUpTo60Mb_fileStill10Mb() {
        assertThat(multipart.getMaxRequestSize()).isEqualTo(DataSize.ofMegabytes(60));
        assertThat(multipart.getMaxFileSize()).isEqualTo(DataSize.ofMegabytes(10));
    }

    // --- helpers

    private Map<String, String> importAll(boolean dryRun) throws Exception {
        var outcomes = new LinkedHashMap<String, String>();
        for (var post : bundle.posts()) {
            var json = json(importPost(admin(), dryRun, post, !dryRun).andExpect(status().isOk()));
            outcomes.put(
                    post.slug().substring(bundle.slug("").length()),
                    json.get("outcome").asText());
        }
        return outcomes;
    }

    private ResultActions importPost(String token, boolean dryRun, FixtureBundle.Post post, boolean withFiles)
            throws Exception {
        var request = multipart(POSTS)
                .file(new MockMultipartFile("post", "", "application/json", mapper.writeValueAsBytes(post.json())));
        request.param("dryRun", String.valueOf(dryRun));
        if (withFiles) {
            for (var image : post.images()) {
                request.file(
                        new MockMultipartFile("images", image.name(), "application/octet-stream", image.content()));
            }
        }
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private JsonNode importSeries(String token, boolean dryRun, List<FixtureBundle.Series> series) throws Exception {
        return json(mvc.perform(post(SERIES)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(seriesBody(dryRun, series)))
                .andExpect(status().isOk()));
    }

    private String seriesBody(boolean dryRun, List<FixtureBundle.Series> series) throws Exception {
        return mapper.writeValueAsString(Map.of(
                "dryRun",
                dryRun,
                "series",
                series.stream()
                        .map(one -> Map.of("slug", one.slug(), "yaml", one.yaml()))
                        .toList()));
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return mapper.readTree(actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static List<String> outcomes(JsonNode items) {
        var list = new ArrayList<String>();
        items.forEach(item -> list.add(item.get("outcome").asText()));
        return list;
    }

    private static List<String> strings(JsonNode array) {
        var list = new ArrayList<String>();
        array.forEach(item -> list.add(item.asText()));
        return list;
    }

    private void assertPublished(String original, String date, String kind) {
        var row = jdbc.queryForMap(
                "SELECT status, kind, published_at, first_published_at, slug_frozen, source_hash, author_id"
                        + " FROM content.posts WHERE slug = ?",
                bundle.slug(original));
        assertThat(row.get("status")).isEqualTo("PUBLISHED");
        assertThat(row.get("kind")).isEqualTo(kind);
        assertThat(((Timestamp) row.get("published_at")).toInstant()).isEqualTo(Instant.parse(date));
        assertThat(((Timestamp) row.get("first_published_at")).toInstant()).isEqualTo(Instant.parse(date));
        assertThat(row.get("slug_frozen")).isEqualTo(true);
        assertThat((String) row.get("source_hash")).matches("[0-9a-f]{64}");
        assertThat(row.get("author_id")).isEqualTo(admin);
    }

    private UUID postId(String original) {
        return jdbc
                .queryForList("SELECT id FROM content.posts WHERE slug = ?", UUID.class, bundle.slug(original))
                .stream()
                .findFirst()
                .orElse(null);
    }

    private String statusOf(String original) {
        return jdbc.queryForObject(
                "SELECT status FROM content.posts WHERE slug = ?", String.class, bundle.slug(original));
    }

    private UUID seriesId(String slug) {
        return jdbc.queryForList("SELECT id FROM content.series WHERE slug = ?", UUID.class, slug).stream()
                .findFirst()
                .orElse(null);
    }

    private List<UUID> lessons(UUID seriesId) {
        return jdbc.queryForList(
                "SELECT post_id FROM content.series_lessons WHERE series_id = ? ORDER BY position",
                UUID.class,
                seriesId);
    }

    private List<String> topicSlugs(UUID postId) {
        return jdbc.queryForList(
                "SELECT t.slug FROM content.post_topics pt JOIN content.topics t ON t.id = pt.topic_id"
                        + " WHERE pt.post_id = ? ORDER BY t.slug",
                String.class,
                postId);
    }

    private List<String> revisions(UUID postId) {
        return jdbc.queryForList(
                "SELECT reason FROM content.post_revisions WHERE post_id = ? ORDER BY number", String.class, postId);
    }

    private List<JsonNode> events(UUID postId) throws Exception {
        var nodes = new ArrayList<JsonNode>();
        for (var row : jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = 'content.post.published'"
                        + " AND payload->>'postId' = ? ORDER BY created_at, id",
                String.class,
                postId.toString())) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    private List<JsonNode> audits(String action, UUID targetId) throws Exception {
        var nodes = new ArrayList<JsonNode>();
        for (var row : jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = 'content.audit.recorded'"
                        + " AND payload->>'action' = ? AND payload->>'targetId' = ? ORDER BY created_at, id",
                String.class,
                action,
                targetId.toString())) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String authorToken() {
        return "Bearer " + tokens.of(author, true, true, Role.MEMBER, Role.AUTHOR);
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
}
