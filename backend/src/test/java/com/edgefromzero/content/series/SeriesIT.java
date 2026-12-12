package com.edgefromzero.content.series;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.content.post.application.Editor;
import com.edgefromzero.content.series.application.ManageSeries;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * CMS-04 against PostgreSQL (skipped without Docker): the Author endpoints (success, validation, a Member's {@code 403},
 * {@code 404}, the conflicts), the public Series and the Post page's {@code series} field (Published Lessons only), and
 * a concurrent place of one Post into two Series.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SeriesIT extends PostgresTestBase {

    private static final String SERIES = "/api/v1/series";
    private static final String PUBLIC = "/api/v1/public/series/";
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
    private ManageSeries manageSeries;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestTokens tokens;
    private String tag;
    private UUID ada;
    private UUID bob;
    private UUID admin;
    private UUID member;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        bob = account("bob", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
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

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String member() {
        return "Bearer " + tokens.of(member, true, true, Role.MEMBER);
    }

    /** A Post of {@code author} stored as the workflow leaves it; the Slug carries the test's tag. */
    private UUID storedPost(String name, String status, UUID author) {
        var id = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status) ? now : null;
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, scheduled_at,"
                        + " first_published_at, slug_frozen)"
                        + " VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', ?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                Timestamp.from(now),
                slug(name),
                title(name),
                EXCERPT,
                "<p>Words</p>",
                "word ".repeat(440),
                status,
                author,
                "PUBLISHED".equals(status) ? Timestamp.from(published) : null,
                "SCHEDULED".equals(status) ? Timestamp.from(now.plus(Duration.ofDays(1))) : null,
                published == null ? null : Timestamp.from(published),
                published != null);
        return id;
    }

    private String slug(String name) {
        return name + "-" + tag;
    }

    private String title(String name) {
        return "Title " + name + " " + tag;
    }

    private ObjectNode body(String title, String slug, String description, String status) {
        var body = mapper.createObjectNode();
        if (title != null) {
            body.put("title", title);
        }
        if (slug != null) {
            body.put("slug", slug);
        }
        if (description != null) {
            body.put("description", description);
        }
        if (status != null) {
            body.put("status", status);
        }
        return body;
    }

    private ObjectNode position(int position) {
        return mapper.createObjectNode().put("position", position);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private UUID series(String name) throws Exception {
        var created = json(send(post(SERIES), ada(), body("Series " + name + " " + tag, null, "About it", "ongoing"))
                .andExpect(status().isCreated()));
        return UUID.fromString(created.get("id").asText());
    }

    private JsonNode place(UUID seriesId, UUID postId, int at) throws Exception {
        return json(send(put(SERIES + "/" + seriesId + "/lessons/" + postId), ada(), position(at))
                .andExpect(status().isOk()));
    }

    private List<String> lessonSlugs(JsonNode detail) {
        var slugs = new ArrayList<String>();
        detail.get("lessons").forEach(lesson -> slugs.add(lesson.get("slug").asText()));
        return slugs;
    }

    private List<Integer> storedPositions(UUID seriesId) {
        return jdbc.queryForList(
                "SELECT position FROM content.series_lessons WHERE series_id = ? ORDER BY position",
                Integer.class,
                seriesId);
    }

    // --- POST /api/v1/series

    @Test
    void createSeries_withoutSlug_derivesItAndAddsASuffixOnAClash() throws Exception {
        var title = "Risk & Sizing " + tag;

        var first = json(send(post(SERIES), ada(), body(title, null, "  About risk  ", "ongoing"))
                .andExpect(status().isCreated()));
        var second =
                json(send(post(SERIES), ada(), body(title, "", "", "completed")).andExpect(status().isCreated()));

        assertThat(first.get("slug").asText()).isEqualTo("risk-sizing-" + tag);
        assertThat(first.get("description").asText()).isEqualTo("About risk");
        assertThat(first.get("status").asText()).isEqualTo("ongoing");
        assertThat(first.get("lessons")).isEmpty();
        assertThat(second.get("slug").asText()).isEqualTo("risk-sizing-" + tag + "-2");
        assertThat(second.get("status").asText()).isEqualTo("completed");
    }

    @Test
    void createSeries_givenSlugTaken_isConflict() throws Exception {
        var slug = "given-" + tag;
        send(post(SERIES), ada(), body("One", slug, "", "ongoing")).andExpect(status().isCreated());

        send(post(SERIES), ada(), body("Two", slug, "", "ongoing"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERIES_SLUG_TAKEN"));
    }

    @Test
    void createSeries_invalidFields_isValidationFailed() throws Exception {
        for (var bad : List.of(
                body("  ", null, "", "ongoing"),
                body("T".repeat(121), null, "", "ongoing"),
                body("T", "Bad Slug", "", "ongoing"),
                body("T", null, "x".repeat(501), "ongoing"),
                body("T", null, null, "ongoing"),
                body("T", null, "", "paused"),
                body("!!!", null, "", "ongoing"))) {
            send(post(SERIES), ada(), bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void createSeries_memberOrGuest_isForbiddenOrUnauthenticated() throws Exception {
        send(post(SERIES), member(), body("T " + tag, null, "", "ongoing")).andExpect(status().isForbidden());
        send(post(SERIES), null, body("T " + tag, null, "", "ongoing")).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/series

    @Test
    void listSeries_showsTheSeriesWithItsLessonCountAndChecksPaging() throws Exception {
        var id = series("listed");
        place(id, storedPost("draft", "DRAFT", ada), 1);

        var page = json(send(get(SERIES).param("size", "100"), ada(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")));

        assertThat(page.get("size").asInt()).isEqualTo(100);
        assertThat(page.get("total").asLong()).isGreaterThanOrEqualTo(1);
        // Other classes share the database: read every page until this test's Series shows up.
        JsonNode row = null;
        for (int n = 0; row == null && n <= page.get("total").asLong() / 100; n++) {
            var items = json(send(get(SERIES).param("size", "100").param("page", String.valueOf(n)), ada(), null))
                    .get("items");
            for (var item : items) {
                if (item.get("id").asText().equals(id.toString())) {
                    row = item;
                }
            }
        }
        assertThat(row).isNotNull();
        assertThat(row.get("lessonCount").asInt()).isEqualTo(1);
        assertThat(row.get("status").asText()).isEqualTo("ongoing");

        send(get(SERIES).param("size", "101"), ada(), null).andExpect(status().isBadRequest());
        send(get(SERIES).param("page", "-1"), ada(), null).andExpect(status().isBadRequest());
        send(get(SERIES), member(), null).andExpect(status().isForbidden());
        send(get(SERIES), null, null).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/series/{id}

    @Test
    void viewSeries_showsEveryLessonWithItsPostStatus() throws Exception {
        var id = series("view");
        place(id, storedPost("pub", "PUBLISHED", ada), 1);
        place(id, storedPost("draft", "DRAFT", ada), 2);

        var detail = json(send(get(SERIES + "/" + id), ada(), null).andExpect(status().isOk()));

        assertThat(lessonSlugs(detail)).containsExactly(slug("pub"), slug("draft"));
        assertThat(detail.get("lessons").get(1).get("status").asText()).isEqualTo("DRAFT");
        assertThat(detail.get("lessons").get(1).get("position").asInt()).isEqualTo(2);
        assertThat(detail.get("lessons").get(0).get("title").asText()).isEqualTo(title("pub"));
    }

    @Test
    void viewSeries_unknownOrMember_isNotFoundOrForbidden() throws Exception {
        send(get(SERIES + "/" + UUID.randomUUID()), ada(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(get(SERIES + "/" + series("hidden")), member(), null).andExpect(status().isForbidden());
    }

    // --- PUT /api/v1/series/{id}

    @Test
    void editSeries_changesFieldsButNotTheSlug() throws Exception {
        var id = series("edit");
        var slug = json(send(get(SERIES + "/" + id), ada(), null)).get("slug").asText();

        var edited = json(send(put(SERIES + "/" + id), ada(), body("Renamed " + tag, "other-slug", "New", "completed"))
                .andExpect(status().isOk()));

        assertThat(edited.get("title").asText()).isEqualTo("Renamed " + tag);
        assertThat(edited.get("description").asText()).isEqualTo("New");
        assertThat(edited.get("status").asText()).isEqualTo("completed");
        assertThat(edited.get("slug").asText()).isEqualTo(slug);
    }

    @Test
    void editSeries_invalidUnknownOrMember_isRefused() throws Exception {
        var id = series("edit-bad");

        send(put(SERIES + "/" + id), ada(), body("", null, "", "ongoing")).andExpect(status().isBadRequest());
        send(put(SERIES + "/" + id), ada(), body("T", null, "", "done")).andExpect(status().isBadRequest());
        send(put(SERIES + "/" + UUID.randomUUID()), ada(), body("T", null, "", "ongoing"))
                .andExpect(status().isNotFound());
        send(put(SERIES + "/" + id), member(), body("T", null, "", "ongoing")).andExpect(status().isForbidden());
    }

    // --- DELETE /api/v1/series/{id}

    @Test
    void deleteSeries_emptyIsDeletedWithLessonsIsConflict() throws Exception {
        var empty = series("gone");
        var full = series("full");
        place(full, storedPost("kept", "DRAFT", ada), 1);

        send(delete(SERIES + "/" + full), ada(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERIES_NOT_EMPTY"));
        send(delete(SERIES + "/" + empty), member(), null).andExpect(status().isForbidden());
        send(delete(SERIES + "/" + empty), ada(), null).andExpect(status().isNoContent());
        send(get(SERIES + "/" + empty), ada(), null).andExpect(status().isNotFound());
        send(delete(SERIES + "/" + empty), ada(), null).andExpect(status().isNotFound());
    }

    // --- PUT /api/v1/series/{id}/lessons/{postId}

    @Test
    void placeLesson_addsReordersAndPutsAPositionAboveTheCountLast() throws Exception {
        var id = series("order");
        var a = storedPost("a", "PUBLISHED", ada);
        var b = storedPost("b", "DRAFT", ada);
        var c = storedPost("c", "PUBLISHED", ada);
        place(id, a, 1);
        place(id, b, 2);
        place(id, c, 99);

        var reordered = place(id, c, 1);

        assertThat(lessonSlugs(reordered)).containsExactly(slug("c"), slug("a"), slug("b"));
        assertThat(lessonSlugs(place(id, c, 3))).containsExactly(slug("a"), slug("b"), slug("c"));
        assertThat(storedPositions(id)).containsExactly(1, 2, 3);
    }

    @Test
    void placeLesson_postOfAnotherSeries_movesItAndClosesTheGapThere() throws Exception {
        var from = series("from");
        var to = series("to");
        var a = storedPost("a", "DRAFT", ada);
        var b = storedPost("b", "DRAFT", ada);
        var c = storedPost("c", "DRAFT", ada);
        place(from, a, 1);
        place(from, b, 2);
        place(from, c, 3);

        var target = place(to, a, 1);

        assertThat(lessonSlugs(target)).containsExactly(slug("a"));
        var source = json(send(get(SERIES + "/" + from), ada(), null));
        assertThat(lessonSlugs(source)).containsExactly(slug("b"), slug("c"));
        assertThat(storedPositions(from)).containsExactly(1, 2);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.series_lessons WHERE post_id = ?", Integer.class, a))
                .isEqualTo(1);
    }

    @Test
    void placeLesson_invalidPositionUnknownPostOrSeries_isRefused() throws Exception {
        var id = series("refused");
        var a = storedPost("a", "DRAFT", ada);

        send(put(SERIES + "/" + id + "/lessons/" + a), ada(), position(0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(SERIES + "/" + id + "/lessons/" + UUID.randomUUID()), ada(), position(1))
                .andExpect(status().isNotFound());
        send(put(SERIES + "/" + UUID.randomUUID() + "/lessons/" + a), ada(), position(1))
                .andExpect(status().isNotFound());
        send(put(SERIES + "/" + id + "/lessons/" + a), member(), position(1)).andExpect(status().isForbidden());
        assertThat(storedPositions(id)).isEmpty();
    }

    @Test
    void placeLesson_anotherAuthorsPost_isNotFoundButAPublisherPlacesIt() throws Exception {
        var id = series("others");
        var bobs = storedPost("bobs", "DRAFT", bob);

        send(put(SERIES + "/" + id + "/lessons/" + bobs), ada(), position(1)).andExpect(status().isNotFound());
        send(put(SERIES + "/" + id + "/lessons/" + bobs), admin(), position(1)).andExpect(status().isOk());

        assertThat(storedPositions(id)).containsExactly(1);
    }

    @Test
    void placeLesson_samePostIntoTwoSeriesConcurrently_leavesOneRowAndOneConflict() throws Exception {
        var first = series("race-1");
        var second = series("race-2");
        var postId = storedPost("race", "DRAFT", ada);
        var holdCommit = new CountDownLatch(1);
        var placed = new CountDownLatch(1);

        // The first place runs in a transaction that waits before its commit; the second then blocks on the Post's
        // unique row and loses once the first commits.
        var winner = CompletableFuture.runAsync(() -> {
            SecurityContextHolder.getContext()
                    .setAuthentication(new TestingAuthenticationToken(ada.toString(), null, "POST_WRITE"));
            try {
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    manageSeries.placeLesson(new Editor(ada, false), first, postId, 1);
                    placed.countDown();
                    await(holdCommit);
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        assertThat(placed.await(30, TimeUnit.SECONDS)).isTrue();
        var loser = CompletableFuture.supplyAsync(() -> {
            try {
                return send(put(SERIES + "/" + second + "/lessons/" + postId), ada(), position(1))
                        .andReturn()
                        .getResponse();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        waitForABlockedLessonInsert();
        holdCommit.countDown();
        winner.get(30, TimeUnit.SECONDS);
        var response = loser.get(30, TimeUnit.SECONDS);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(mapper.readTree(response.getContentAsString()).get("code").asText())
                .isEqualTo("POST_IN_OTHER_SERIES");
        assertThat(jdbc.queryForList(
                        "SELECT series_id FROM content.series_lessons WHERE post_id = ?", UUID.class, postId))
                .containsExactly(first);
        assertThat(storedPositions(second)).isEmpty();
    }

    private void waitForABlockedLessonInsert() throws InterruptedException {
        var deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            var waiting = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                            + " AND query LIKE 'INSERT INTO content.series_lessons%'",
                    Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("The second place never waited on the first one's Lesson row.");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The test never released the first transaction.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // --- DELETE /api/v1/series/{id}/lessons/{postId}

    @Test
    void removeLesson_closesTheGapAndLeavesThePostAlone() throws Exception {
        var id = series("remove");
        var a = storedPost("a", "PUBLISHED", ada);
        var b = storedPost("b", "PUBLISHED", ada);
        var c = storedPost("c", "DRAFT", ada);
        place(id, a, 1);
        place(id, b, 2);
        place(id, c, 3);

        send(delete(SERIES + "/" + id + "/lessons/" + b), ada(), null).andExpect(status().isNoContent());

        assertThat(lessonSlugs(json(send(get(SERIES + "/" + id), ada(), null)))).containsExactly(slug("a"), slug("c"));
        assertThat(storedPositions(id)).containsExactly(1, 2);
        assertThat(jdbc.queryForObject("SELECT status FROM content.posts WHERE id = ?", String.class, b))
                .isEqualTo("PUBLISHED");
    }

    @Test
    void removeLesson_notALessonUnknownSeriesOrMember_isRefused() throws Exception {
        var id = series("remove-bad");
        var a = storedPost("a", "DRAFT", ada);
        place(id, a, 1);

        send(delete(SERIES + "/" + id + "/lessons/" + UUID.randomUUID()), ada(), null)
                .andExpect(status().isNotFound());
        send(delete(SERIES + "/" + UUID.randomUUID() + "/lessons/" + a), ada(), null)
                .andExpect(status().isNotFound());
        send(delete(SERIES + "/" + id + "/lessons/" + a), member(), null).andExpect(status().isForbidden());
        assertThat(storedPositions(id)).containsExactly(1);
    }

    // --- GET /api/v1/public/series/{slug} and the Post page's series field

    @Test
    void viewPublicSeries_listsPublishedLessonsOnlyNumberedByRank() throws Exception {
        var id = series("public");
        var slug = json(send(get(SERIES + "/" + id), ada(), null)).get("slug").asText();
        place(id, storedPost("one", "PUBLISHED", ada), 1);
        place(id, storedPost("draft", "DRAFT", ada), 2);
        place(id, storedPost("sched", "SCHEDULED", ada), 3);
        place(id, storedPost("gone", "UNPUBLISHED", ada), 4);
        place(id, storedPost("two", "PUBLISHED", ada), 5);

        var result = send(get(PUBLIC + slug), null, null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60"));
        var raw = result.andReturn().getResponse().getContentAsString();
        var found = mapper.readTree(raw);

        assertThat(found.get("title").asText()).isEqualTo("Series public " + tag);
        assertThat(found.get("status").asText()).isEqualTo("ongoing");
        assertThat(lessonSlugs(found)).containsExactly(slug("one"), slug("two"));
        assertThat(found.get("lessons").get(1).get("position").asInt()).isEqualTo(2);
        assertThat(found.get("lessons").get(0).get("readingMinutes").asInt()).isEqualTo(2);
        assertThat(found.get("lessons").get(0).get("displayTitle").asText()).isEqualTo(title("one"));
        for (var hidden : List.of("draft", "sched", "gone")) {
            assertThat(raw).doesNotContain(slug(hidden)).doesNotContain(title(hidden));
        }
    }

    @Test
    void viewPublicSeries_noPublishedLessonIsEmptyUnknownIsNotFound() throws Exception {
        var id = series("empty");
        var slug = json(send(get(SERIES + "/" + id), ada(), null)).get("slug").asText();
        place(id, storedPost("draft", "DRAFT", ada), 1);

        send(get(PUBLIC + slug), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lessons").isEmpty());
        send(get(PUBLIC + "no-such-series-" + tag), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void publicPost_lessonHasSeriesNavigationSkippingUnpublishedLessons() throws Exception {
        var id = series("nav");
        var seriesSlug =
                json(send(get(SERIES + "/" + id), ada(), null)).get("slug").asText();
        place(id, storedPost("one", "PUBLISHED", ada), 1);
        place(id, storedPost("draft", "DRAFT", ada), 2);
        place(id, storedPost("two", "PUBLISHED", ada), 3);
        place(id, storedPost("sched", "SCHEDULED", ada), 4);
        place(id, storedPost("three", "PUBLISHED", ada), 5);

        var raw = send(get("/api/v1/public/posts/" + slug("two")), null, null)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        var nav = mapper.readTree(raw).get("series");

        assertThat(nav.get("slug").asText()).isEqualTo(seriesSlug);
        assertThat(nav.get("position").asInt()).isEqualTo(2);
        assertThat(nav.get("total").asInt()).isEqualTo(3);
        assertThat(nav.get("previous").get("slug").asText()).isEqualTo(slug("one"));
        assertThat(nav.get("next").get("slug").asText()).isEqualTo(slug("three"));
        assertThat(nav.get("next").get("title").asText()).isEqualTo(title("three"));
        assertThat(raw).doesNotContain(slug("draft")).doesNotContain(slug("sched"));

        var first = mapper.readTree(send(get("/api/v1/public/posts/" + slug("one")), null, null)
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .get("series");
        assertThat(first.get("previous").isNull()).isTrue();
        assertThat(first.get("position").asInt()).isEqualTo(1);
    }

    @Test
    void publicPost_notALesson_hasNoSeriesField() throws Exception {
        storedPost("alone", "PUBLISHED", ada);

        var post = mapper.readTree(send(get("/api/v1/public/posts/" + slug("alone")), null, null)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());

        assertThat(post.has("series")).isFalse();
    }
}
