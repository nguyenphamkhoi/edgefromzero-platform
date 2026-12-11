package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CMS-05 against PostgreSQL (skipped without Docker): the Topic page and the Gotchas list, Published Posts only, the
 * {@code 404} that keeps a Draft's Topic name private, paging bounds, and CMS-01's find-or-create seen through the
 * Topic page.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class BrowsePublicPostsIT extends PostgresTestBase {

    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    private static final String GOTCHAS = "/api/v1/public/gotchas";
    /**
     * Each test's Posts are newer than every earlier one and than any Post published at the real time, but older than
     * CMS-12's test Posts (36 500 days ahead), so CMS-12's list tests still see their own Posts first.
     */
    private static final AtomicInteger CLOCK = new AtomicInteger();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private AccessTokenIssuer issuer;

    private String tag;
    private UUID ada;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = "ada" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Name ada', 'ACTIVE', ?, 0)",
                ada,
                now,
                now,
                handle + "@example.com",
                handle,
                now);
        for (var role : List.of(Role.MEMBER, Role.AUTHOR)) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    ada,
                    role.name(),
                    now);
        }
    }

    private String topic(String slug, String name) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                slug,
                name);
        return slug;
    }

    /** A Post stored as the workflow leaves it, linked to the Topics of {@code topicSlugs}. */
    private String stored(String name, String status, String kind, String errorText, String... topicSlugs) {
        var slug = name + "-" + tag;
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status)
                ? now.plus(Duration.ofDays(30000L + CLOCK.incrementAndGet()))
                : null;
        var postId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, error_text, body_html, body_text, status, author_id, published_at,"
                        + " scheduled_at, first_published_at, slug_frozen)"
                        + " VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, ?, ?, '<p>Words</p>', 'Words', ?, ?, ?, ?, ?, ?)",
                postId,
                Timestamp.from(now),
                Timestamp.from(now),
                slug,
                "Title " + name,
                EXCERPT,
                kind,
                errorText,
                status,
                ada,
                "PUBLISHED".equals(status) ? Timestamp.from(published) : null,
                "SCHEDULED".equals(status) ? Timestamp.from(now.plus(Duration.ofDays(1))) : null,
                published == null ? null : Timestamp.from(published),
                published != null);
        for (var topicSlug : topicSlugs) {
            jdbc.update(
                    "INSERT INTO content.post_topics (post_id, topic_id, created_at)"
                            + " SELECT ?, id, ? FROM content.topics WHERE slug = ?",
                    postId,
                    Timestamp.from(now),
                    topicSlug);
        }
        return slug;
    }

    private String article(String name, String status, String... topicSlugs) {
        return stored(name, status, "article", null, topicSlugs);
    }

    private JsonNode json(String path) throws Exception {
        var body = mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return mapper.readTree(body);
    }

    private static List<String> slugs(JsonNode page) {
        var slugs = new ArrayList<String>();
        page.get("items").forEach(item -> slugs.add(item.get("slug").asText()));
        return slugs;
    }

    private static String topicPath(String slug) {
        return "/api/v1/public/topics/" + slug + "/posts";
    }

    // --- GET /api/v1/public/topics/{slug}/posts

    @Test
    void listTopicPosts_mixedStatuses_listsPublishedNewestFirstWithTheTopic() throws Exception {
        var risk = topic("risk-" + tag, "Risk " + tag);
        var other = topic("other-" + tag, "Other " + tag);
        var older = article("older", "PUBLISHED", risk, other);
        var newer = stored("newer", "PUBLISHED", "gotcha", "KeyError: 'close'", risk);
        article("draft", "DRAFT", risk);
        article("gone", "UNPUBLISHED", risk);
        article("elsewhere", "PUBLISHED", other);

        var page = json(topicPath(risk));

        assertThat(page.get("topic").get("slug").asText()).isEqualTo(risk);
        assertThat(page.get("topic").get("name").asText()).isEqualTo("Risk " + tag);
        assertThat(slugs(page)).containsExactly(newer, older);
        assertThat(page.get("total").asLong()).isEqualTo(2);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("items").get(0).get("displayTitle").asText()).isEqualTo("KeyError: 'close'");
        assertThat(page.get("items").get(1).get("topics")).hasSize(2);
        assertThat(page.get("items").get(1).has("author")).isFalse();
    }

    @Test
    void listTopicPosts_pageOf25_answersEveryPostWithItsTopics() throws Exception {
        var many = topic("many-" + tag, "Many " + tag);
        var expected = new ArrayList<String>();
        for (var i = 0; i < 26; i++) {
            expected.add(0, article("many" + i, "PUBLISHED", many, topic("t" + i + "-" + tag, "T" + i + " " + tag)));
        }

        var first = json(topicPath(many) + "?size=25");
        var second = json(topicPath(many) + "?page=1&size=25");

        assertThat(slugs(first)).containsExactlyElementsOf(expected.subList(0, 25));
        first.get("items").forEach(item -> assertThat(item.get("topics")).hasSize(2));
        assertThat(slugs(second)).containsExactly(expected.get(25));
        assertThat(first.get("total").asLong()).isEqualTo(26);
        assertThat(json(topicPath(many) + "?page=9&size=25").get("items")).isEmpty();
    }

    @Test
    void listTopicPosts_nothingPublishedOrUnknown_isNotFoundWithoutTheName() throws Exception {
        var secret = topic("secret-" + tag, "Secret plans " + tag);
        article("draft", "DRAFT", secret);
        article("review", "IN_REVIEW", secret);
        article("later", "SCHEDULED", secret);
        article("gone", "UNPUBLISHED", secret);

        var bodies = new ArrayList<String>();
        for (var slug : List.of(secret, "missing-" + tag)) {
            bodies.add(mvc.perform(get(topicPath(slug)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString()
                    .replace(slug, "<slug>"));
        }

        assertThat(bodies).allMatch(body -> !body.contains("Secret plans") && !body.contains("Title"));
        assertThat(bodies.stream().distinct()).hasSize(1);
    }

    @Test
    void listTopicPosts_pagingOutOfBounds_isValidationFailed() throws Exception {
        var risk = topic("bounds-" + tag, "Bounds " + tag);
        article("one", "PUBLISHED", risk);

        for (var query : List.of("?page=-1", "?size=0", "?size=101")) {
            mvc.perform(get(topicPath(risk) + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void listTopicPosts_twoSpellingsThroughThePostApi_shareOneTopicWithTheFirstName() throws Exception {
        var token = "Bearer " + new TestTokens(issuer).of(ada, true, true, Role.MEMBER, Role.AUTHOR);
        var first = createDraft(token, "First " + tag, "Shared Topic " + tag);
        var second = createDraft(token, "Second " + tag, "shared topic " + tag + "!!");
        publish(first);
        publish(second);

        var page = json(topicPath("shared-topic-" + tag));

        assertThat(page.get("topic").get("name").asText()).isEqualTo("Shared Topic " + tag);
        assertThat(slugs(page)).containsExactly(second, first);
        var empty = mapper.createObjectNode()
                .put("title", "Empty " + tag)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", "<p>Words</p>");
        empty.putArray("topics").add("???");
        mvc.perform(post("/api/v1/posts")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(empty)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private String createDraft(String token, String title, String topicName) throws Exception {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", "<p>Words</p>");
        body.putArray("topics").add(topicName);
        var created = mvc.perform(post("/api/v1/posts")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return mapper.readTree(created).get("slug").asText();
    }

    /** Publishes a Draft as the workflow would, newer than every Post before. */
    private void publish(String slug) {
        var at = Timestamp.from(Instant.now().plus(Duration.ofDays(30000L + CLOCK.incrementAndGet())));
        jdbc.update(
                "UPDATE content.posts SET status = 'PUBLISHED', published_at = ?, first_published_at = ?,"
                        + " slug_frozen = TRUE WHERE slug = ?",
                at,
                at,
                slug);
    }

    // --- GET /api/v1/public/gotchas

    @Test
    void listGotchas_gotchaAndArticle_listsPublishedGotchasTitledWithTheirErrorText() throws Exception {
        var python = topic("python-" + tag, "Python " + tag);
        var errorText = "ValueError: <b>bad</b> & 'quoted' " + tag;
        var gotcha = stored("gotcha", "PUBLISHED", "gotcha", errorText, python);
        stored("hidden", "DRAFT", "gotcha", "Hidden error " + tag, python);
        article("article", "PUBLISHED", python);

        var page = json(GOTCHAS + "?size=100");

        var entries = new ArrayList<JsonNode>();
        page.get("items").forEach(entries::add);
        assertThat(entries).allMatch(entry -> entry.get("errorText").asText().length() > 0);
        var mine = entries.stream()
                .filter(entry -> entry.get("slug").asText().endsWith(tag))
                .toList();
        assertThat(mine).hasSize(1);
        var entry = mine.get(0);
        assertThat(entries.get(0)).isEqualTo(entry);
        assertThat(entry.get("slug").asText()).isEqualTo(gotcha);
        assertThat(entry.get("errorText").asText()).isEqualTo(errorText);
        assertThat(entry.get("excerpt").asText()).isEqualTo(EXCERPT);
        assertThat(entry.has("publishedAt")).isTrue();
        assertThat(entry.has("title")).isFalse();
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(entries.size());
    }

    @Test
    void listGotchas_defaultPageAndPagingOutOfBounds_isTwentyOrValidationFailed() throws Exception {
        assertThat(json(GOTCHAS).get("size").asInt()).isEqualTo(20);
        assertThat(json(GOTCHAS + "?page=100000&size=100").get("items")).isEmpty();
        for (var query : List.of("?page=-1", "?size=0", "?size=101")) {
            mvc.perform(get(GOTCHAS + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }
}
