package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.testsupport.PostgresTestBase;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CMS-12 against PostgreSQL (skipped without Docker): the two public Post reads, Published Posts only, paging bounds,
 * the Author through the directory (null when gone) and the Repo tag link from configuration.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PublicPostsIT extends PostgresTestBase {

    private static final String PATH = "/api/v1/public/posts";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";
    /** Each test's Posts are newer than every earlier one, so a list test sees its own Posts first. */
    private static final AtomicInteger CLOCK = new AtomicInteger();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    private String tag;
    private UUID ada;

    @BeforeEach
    void setUp() {
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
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

    /** A Post stored as the workflow leaves it; a Published one gets a {@code published_at} newer than any before. */
    private String post(String name, String status, UUID author, String repoRef) {
        var slug = name + "-" + tag;
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status)
                ? now.plus(Duration.ofDays(36500L + CLOCK.incrementAndGet()))
                : null;
        var postId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, scheduled_at,"
                        + " first_published_at, slug_frozen, repo_ref)"
                        + " VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                postId,
                Timestamp.from(now),
                Timestamp.from(now),
                slug,
                "Title " + name,
                EXCERPT,
                "<h2>Intro</h2><p>Words</p>",
                "Intro " + "word ".repeat(500),
                status,
                author,
                "PUBLISHED".equals(status) ? Timestamp.from(published) : null,
                "SCHEDULED".equals(status) ? Timestamp.from(now.plus(Duration.ofDays(1))) : null,
                published == null ? null : Timestamp.from(published),
                published != null,
                repoRef);
        var topicId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO content.topics (id, created_at, updated_at, created_by, updated_by, slug, name)"
                        + " VALUES (?, ?, ?, 'it', 'it', ?, ?)",
                topicId,
                Timestamp.from(now),
                Timestamp.from(now),
                "risk-" + name + "-" + tag,
                "Risk " + name + " " + tag);
        jdbc.update(
                "INSERT INTO content.post_topics (post_id, topic_id, created_at) VALUES (?, ?, ?)",
                postId,
                topicId,
                Timestamp.from(now));
        return slug;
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

    // --- GET /api/v1/public/posts

    @Test
    void listPublicPosts_mixedStatuses_listsPublishedNewestFirstWithoutToken() throws Exception {
        var older = post("older", "PUBLISHED", ada, null);
        var newer = post("newer", "PUBLISHED", ada, null);
        post("draft", "DRAFT", ada, null);
        post("review", "IN_REVIEW", ada, null);
        post("later", "SCHEDULED", ada, null);
        post("gone", "UNPUBLISHED", ada, null);
        var published =
                jdbc.queryForObject("SELECT count(*) FROM content.posts WHERE status = 'PUBLISHED'", Long.class);

        var page = json(PATH + "?size=2");

        var slugs = new ArrayList<String>();
        page.get("items").forEach(item -> slugs.add(item.get("slug").asText()));
        assertThat(slugs).containsExactly(newer, older);
        assertThat(page.get("total").asLong()).isEqualTo(published);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(2);
        var first = page.get("items").get(0);
        assertThat(first.get("displayTitle").asText()).isEqualTo("Title newer");
        assertThat(first.get("readingMinutes").asInt()).isEqualTo(2);
        assertThat(first.get("topics").get(0).get("name").asText()).isEqualTo("Risk newer " + tag);
        assertThat(first.has("bodyHtml")).isFalse();
        assertThat(first.has("author")).isFalse();
    }

    @Test
    void listPublicPosts_defaultPage_isTwentyAndPagePastTheEndIsEmpty() throws Exception {
        post("one", "PUBLISHED", ada, null);

        assertThat(json(PATH).get("size").asInt()).isEqualTo(20);
        assertThat(json(PATH + "?page=100000&size=100").get("items")).isEmpty();
    }

    @Test
    void listPublicPosts_pageOf25_answersWithEveryPostAndItsTopics() throws Exception {
        var slugs = new ArrayList<String>();
        for (var i = 0; i < 25; i++) {
            slugs.add(0, post("many" + i, "PUBLISHED", account("au" + i, Role.MEMBER, Role.AUTHOR), null));
        }

        var page = json(PATH + "?size=25");

        var listed = new ArrayList<String>();
        page.get("items").forEach(item -> {
            listed.add(item.get("slug").asText());
            assertThat(item.get("topics")).hasSize(1);
        });
        assertThat(listed).containsExactlyElementsOf(slugs);
    }

    @Test
    void listPublicPosts_pagingOutOfBounds_isValidationFailed() throws Exception {
        for (var query : List.of("?page=-1", "?size=0", "?size=101")) {
            mvc.perform(get(PATH + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        // Not a number: the common handler's answer for an unreadable parameter.
        mvc.perform(get(PATH + "?page=x")).andExpect(status().isBadRequest());
    }

    // --- GET /api/v1/public/posts/{slug}

    @Test
    void viewPublicPost_published_answersBodyAuthorTopicsAndRepoUrl() throws Exception {
        var slug = post("view", "PUBLISHED", ada, "v1.0/risk");

        var view = json(PATH + "/" + slug);

        assertThat(view.get("slug").asText()).isEqualTo(slug);
        assertThat(view.get("bodyHtml").asText()).isEqualTo("<h2>Intro</h2><p>Words</p>");
        assertThat(view.get("readingMinutes").asInt()).isEqualTo(2);
        assertThat(view.get("author").get("displayName").asText()).isEqualTo("Name ada");
        assertThat(view.get("author").has("id")).isFalse();
        assertThat(view.get("repoRef").asText()).isEqualTo("v1.0/risk");
        assertThat(view.get("repoUrl").asText())
                .isEqualTo("https://github.com/nguyenphamkhoi/edgefromzero-trading/tree/v1.0%2Frisk");
        assertThat(view.get("updatedAt").isNull()).isTrue();
        assertThat(view.get("topics")).hasSize(1);
    }

    @Test
    void viewPublicPost_authorNullOrDeleted_hasNullAuthor() throws Exception {
        var orphan = post("orphan", "PUBLISHED", null, null);
        var gone = post("gone", "PUBLISHED", UUID.randomUUID(), null);

        assertThat(json(PATH + "/" + orphan).get("author").isNull()).isTrue();
        assertThat(json(PATH + "/" + gone).get("author").isNull()).isTrue();
        assertThat(json(PATH + "/" + gone).get("repoUrl").isNull()).isTrue();
    }

    @Test
    void viewPublicPost_notPublishedOrUnknown_isNotFoundWithTheSameAnswer() throws Exception {
        var details = new ArrayList<String>();
        for (var status : List.of("DRAFT", "IN_REVIEW", "SCHEDULED", "UNPUBLISHED")) {
            var slug = post(status.toLowerCase().replace('_', '-'), status, ada, null);
            details.add(mvc.perform(get(PATH + "/" + slug))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString()
                    .replace(slug, "<slug>"));
        }
        details.add(mvc.perform(get(PATH + "/missing-" + tag))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .replace("missing-" + tag, "<slug>"));

        assertThat(details).allMatch(body -> !body.contains("Title"));
        assertThat(details.stream().distinct()).hasSize(1);
    }
}
