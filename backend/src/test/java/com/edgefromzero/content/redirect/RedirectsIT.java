package com.edgefromzero.content.redirect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.content.facade.PostDirectory;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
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

/**
 * CMS-06 against PostgreSQL (skipped without Docker): the slug change and the four Redirect endpoints with their five
 * cases, the public {@code 301} with its hit count, {@code PostDirectory.resolveRedirect}, the collapse of a three-step
 * rename, a change back refused as a loop, the frozen Slug of CMS-02, the {@code -2} suffix for an old Slug, the event
 * and audit entries in the outbox, and two concurrent slug changes.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RedirectsIT extends PostgresTestBase {

    private static final String REDIRECTS = "/api/v1/admin/redirects";
    private static final String PUBLIC = "/api/v1/public/posts/";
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

    private TestTokens tokens;
    private UUID ada;
    private UUID admin;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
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

    /** An Author, a Moderator and an Administrator without the second factor. */
    private List<String> forbidden() {
        return List.of(
                ada(),
                "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.MODERATOR),
                "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN));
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

    /** A Post stored as the workflow leaves it, version 1; the Slug is frozen once it was published. */
    private UUID storedPost(String name, String status) {
        var id = UUID.randomUUID();
        var now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var published = "PUBLISHED".equals(status) || "UNPUBLISHED".equals(status);
        jdbc.update(
                "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, version, slug, title,"
                        + " excerpt, kind, body_html, body_text, status, author_id, published_at, first_published_at,"
                        + " slug_frozen) VALUES (?, ?, ?, 'it', 'it', 1, ?, ?, ?, 'article', '<p>Words</p>', 'Words',"
                        + " ?, ?, ?, ?, ?)",
                id,
                Timestamp.from(now),
                Timestamp.from(now),
                slug(name),
                "Title " + name,
                EXCERPT,
                status,
                ada,
                "PUBLISHED".equals(status) ? Timestamp.from(now) : null,
                published ? Timestamp.from(now) : null,
                published);
        return id;
    }

    private String slug(String name) {
        return name + "-" + tag;
    }

    private String path(String name) {
        return "/posts/" + slug(name) + "/";
    }

    private ObjectNode slugChange(String newName, long version) {
        return mapper.createObjectNode().put("newSlug", slug(newName)).put("version", version);
    }

    private ResultActions changeSlug(UUID postId, String newName, long version) throws Exception {
        return send(put("/api/v1/admin/posts/" + postId + "/slug"), admin(), slugChange(newName, version));
    }

    private ObjectNode redirectBody(String from, String to) {
        return mapper.createObjectNode().put("fromPath", from).put("toPath", to);
    }

    private ObjectNode target(String to) {
        return mapper.createObjectNode().put("toPath", to);
    }

    private UUID createRedirect(String from, String to) throws Exception {
        var created =
                json(send(post(REDIRECTS), admin(), redirectBody(from, to)).andExpect(status().isCreated()));
        return UUID.fromString(created.get("id").asText());
    }

    private String targetOf(String from) {
        return jdbc
                .queryForList("SELECT to_path FROM content.redirects WHERE from_path = ?", String.class, from)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private long hits(String from) {
        return jdbc.queryForObject("SELECT hits FROM content.redirects WHERE from_path = ?", Long.class, from);
    }

    private List<JsonNode> outbox(String type, String key, String value) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = ? AND payload->>? = ?"
                        + " ORDER BY created_at, id",
                String.class,
                type,
                key,
                value);
        var nodes = new ArrayList<JsonNode>();
        for (var row : rows) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    private List<JsonNode> audits(String action, String targetId) throws Exception {
        return outbox("content.audit.recorded", "targetId", targetId).stream()
                .filter(node -> action.equals(node.get("action").asText()))
                .toList();
    }

    // --- PUT /api/v1/admin/posts/{id}/slug

    @Test
    void changePostSlug_published_changesTheSlugWithRedirectEventAndAudit() throws Exception {
        var id = storedPost("old", "PUBLISHED");

        changeSlug(id, "new", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug("new")))
                .andExpect(jsonPath("$.slugFrozen").value(true))
                .andExpect(jsonPath("$.version").value(2));

        assertThat(targetOf(path("old"))).isEqualTo(path("new"));
        var events = outbox("content.post.slug-changed", "postId", id.toString());
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.get("oldSlug").asText()).isEqualTo(slug("old"));
            assertThat(event.get("newSlug").asText()).isEqualTo(slug("new"));
        });
        var changed = audits("post.slug-changed", id.toString());
        assertThat(changed).singleElement().satisfies(entry -> {
            assertThat(entry.get("before").get("slug").asText()).isEqualTo(slug("old"));
            assertThat(entry.get("after").get("slug").asText()).isEqualTo(slug("new"));
            assertThat(entry.get("actorId").asText()).isEqualTo(admin.toString());
        });
        var redirectId =
                jdbc.queryForObject("SELECT id FROM content.redirects WHERE from_path = ?", UUID.class, path("old"));
        assertThat(audits("redirect.created", redirectId.toString())).hasSize(1);
    }

    @Test
    void changePostSlug_endToEnd_oldPathAnswers301AndAChangeBackIsALoop() throws Exception {
        var id = storedPost("first", "PUBLISHED");
        changeSlug(id, "second", 1).andExpect(status().isOk());

        mvc.perform(get(PUBLIC + slug("first")))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", PUBLIC + slug("second")));
        mvc.perform(get(PUBLIC + slug("second")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value(slug("second")));
        assertThat(hits(path("first"))).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT last_hit_at FROM content.redirects WHERE from_path = ?",
                        Timestamp.class,
                        path("first")))
                .isNotNull();

        changeSlug(id, "first", 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_LOOP"));
        assertThat(jdbc.queryForObject("SELECT slug FROM content.posts WHERE id = ?", String.class, id))
                .isEqualTo(slug("second"));
    }

    @Test
    void changePostSlug_threeStepRename_collapsesEveryRedirectToOneHop() throws Exception {
        var id = storedPost("one", "PUBLISHED");

        changeSlug(id, "two", 1).andExpect(status().isOk());
        changeSlug(id, "three", 2).andExpect(status().isOk());
        changeSlug(id, "four", 3).andExpect(status().isOk());

        assertThat(targetOf(path("one"))).isEqualTo(path("four"));
        assertThat(targetOf(path("two"))).isEqualTo(path("four"));
        assertThat(targetOf(path("three"))).isEqualTo(path("four"));
        mvc.perform(get(PUBLIC + slug("one")))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", PUBLIC + slug("four")));
    }

    @Test
    void changePostSlug_invalid_isValidationFailed() throws Exception {
        var id = storedPost("valid", "PUBLISHED");
        var badSlug = mapper.createObjectNode().put("newSlug", "Not A Slug").put("version", 1);
        var tooLong = mapper.createObjectNode().put("newSlug", "a".repeat(81)).put("version", 1);
        var noVersion = mapper.createObjectNode().put("newSlug", "fine");

        for (var body : List.of(badSlug, tooLong, noVersion)) {
            send(put("/api/v1/admin/posts/" + id + "/slug"), admin(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void changePostSlug_withoutRedirectManage_isForbidden() throws Exception {
        var id = storedPost("guarded", "PUBLISHED");

        for (var token : forbidden()) {
            send(put("/api/v1/admin/posts/" + id + "/slug"), token, slugChange("other", 1))
                    .andExpect(status().isForbidden());
        }
        assertThat(targetOf(path("guarded"))).isNull();
    }

    @Test
    void changePostSlug_unknownPost_isNotFound() throws Exception {
        changeSlug(UUID.randomUUID(), "anything", 1).andExpect(status().isNotFound());
    }

    @Test
    void changePostSlug_conflicts_areAnsweredByCode() throws Exception {
        var draft = storedPost("draft", "DRAFT");
        var held = storedPost("held", "DRAFT");
        var mine = storedPost("mine", "PUBLISHED");
        var other = storedPost("other", "PUBLISHED");
        changeSlug(other, "other-new", 1).andExpect(status().isOk());

        changeSlug(draft, "draft-new", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_NOT_FROZEN"));
        changeSlug(mine, "held", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_TAKEN"));
        changeSlug(mine, "other", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_EXISTS"));
        changeSlug(mine, "mine-new", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_VERSION_CONFLICT"));
        assertThat(held).isNotNull();
    }

    @Test
    void changePostSlug_twoConcurrentChanges_oneWins() throws Exception {
        var id = storedPost("race", "PUBLISHED");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (var name : List.of("race-a", "race-b")) {
                calls.add(() -> {
                    start.await();
                    return changeSlug(id, name, 1).andReturn().getResponse().getStatus();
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
        assertThat(outbox("content.post.slug-changed", "postId", id.toString())).hasSize(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.redirects WHERE from_path = ?", Long.class, path("race")))
                .isEqualTo(1);
    }

    // --- the frozen Slug (hand-over from CMS-02) and the slug generator

    private ObjectNode edit(String title, long version) {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", "<p>Hello world</p>")
                .put("version", version);
        body.putArray("topics").add("Risk");
        return body;
    }

    private JsonNode createPost(String title) throws Exception {
        var body = edit(title, 0);
        body.remove("version");
        return json(send(post("/api/v1/posts"), ada(), body).andExpect(status().isCreated()));
    }

    private JsonNode editPost(UUID id, String title, long version) throws Exception {
        return json(
                send(put("/api/v1/posts/" + id), ada(), edit(title, version)).andExpect(status().isOk()));
    }

    @Test
    void slugFrozen_afterFirstPublication_titleEditsNeverChangeTheSlugAgain() throws Exception {
        var id = UUID.fromString(createPost("Freeze " + tag).get("id").asText());
        var draft = editPost(id, "Thawed " + tag, 0);
        assertThat(draft.get("slug").asText()).isEqualTo("thawed-" + tag);

        send(post("/api/v1/posts/" + id + "/submit"), ada(), null).andExpect(status().isOk());
        send(post("/api/v1/posts/" + id + "/approve"), admin(), null).andExpect(status().isOk());
        var live = editPost(id, "Live " + tag, 3);
        assertThat(live.get("slug").asText()).isEqualTo("thawed-" + tag);
        assertThat(live.get("slugFrozen").asBoolean()).isTrue();

        send(post("/api/v1/posts/" + id + "/unpublish"), admin(), null).andExpect(status().isOk());
        var unpublished = editPost(id, "Gone " + tag, 5);
        send(post("/api/v1/posts/" + id + "/submit"), ada(), null).andExpect(status().isOk());
        send(post("/api/v1/posts/" + id + "/approve"), admin(), null).andExpect(status().isOk());
        var again = editPost(id, "Again " + tag, 8);

        assertThat(unpublished.get("slug").asText()).isEqualTo("thawed-" + tag);
        assertThat(again.get("slug").asText()).isEqualTo("thawed-" + tag);
    }

    @Test
    void createPost_titleOfAnOldSlugThatRedirects_getsTheSuffix() throws Exception {
        var id = storedPost("reused", "PUBLISHED");
        changeSlug(id, "renamed", 1).andExpect(status().isOk());

        var created = createPost("Reused " + tag);

        assertThat(created.get("slug").asText()).isEqualTo(slug("reused") + "-2");
    }

    // --- the public 301 and PostDirectory.resolveRedirect

    @Test
    void viewPublicPost_redirectToAnUnpublishedPost_isNotFoundAndCountsNothing() throws Exception {
        var id = storedPost("hidden", "PUBLISHED");
        changeSlug(id, "hidden-new", 1).andExpect(status().isOk());
        jdbc.update("UPDATE content.posts SET status = 'UNPUBLISHED' WHERE id = ?", id);

        mvc.perform(get(PUBLIC + slug("hidden"))).andExpect(status().isNotFound());
        mvc.perform(get(PUBLIC + "No-Such-Slug")).andExpect(status().isNotFound());
        assertThat(hits(path("hidden"))).isZero();
        assertThat(directory.resolveRedirect(path("hidden"))).isEmpty();
    }

    @Test
    void resolveRedirect_withOrWithoutSlash_answersTheFinalPathAndCountsNothing() throws Exception {
        var id = storedPost("facade", "PUBLISHED");
        changeSlug(id, "facade-new", 1).andExpect(status().isOk());

        assertThat(directory.resolveRedirect(path("facade"))).contains(path("facade-new"));
        assertThat(directory.resolveRedirect("/posts/" + slug("facade"))).contains(path("facade-new"));
        assertThat(directory.resolveRedirect(path("facade-new"))).isEmpty();
        assertThat(directory.resolveRedirect("https://evil.example/posts/x/")).isEmpty();
        assertThat(directory.resolveRedirect(null)).isEmpty();
        assertThat(hits(path("facade"))).isZero();
    }

    // --- GET /api/v1/admin/redirects

    @Test
    void searchRedirects_query_findsEitherPathNewestFirst() throws Exception {
        storedPost("target", "PUBLISHED");
        createRedirect(path("src-a"), path("target"));
        createRedirect(path("src-b"), path("target"));

        var page = json(send(get(REDIRECTS + "?q=" + tag + "&size=100"), admin(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")));

        var froms = new ArrayList<String>();
        page.get("items").forEach(item -> froms.add(item.get("fromPath").asText()));
        assertThat(froms).containsExactly(path("src-b"), path("src-a"));
        assertThat(page.get("total").asLong()).isEqualTo(2);
        var first = page.get("items").get(0);
        assertThat(first.get("toPath").asText()).isEqualTo(path("target"));
        assertThat(first.get("statusCode").asInt()).isEqualTo(301);
        assertThat(first.get("hits").asLong()).isZero();
        assertThat(first.get("lastHitAt").isNull()).isTrue();
        assertThat(json(send(get(REDIRECTS + "?q=" + slug("src-a")), admin(), null))
                        .get("total")
                        .asLong())
                .isEqualTo(1);
    }

    @Test
    void searchRedirects_outOfRange_isValidationFailed() throws Exception {
        for (var query : List.of("?size=101", "?size=0", "?page=-1", "?q=" + "x".repeat(101))) {
            send(get(REDIRECTS + query), admin(), null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void searchRedirects_withoutRedirectManage_isForbidden() throws Exception {
        for (var token : forbidden()) {
            send(get(REDIRECTS), token, null).andExpect(status().isForbidden());
        }
        mvc.perform(get(REDIRECTS)).andExpect(status().isUnauthorized());
    }

    // --- POST /api/v1/admin/redirects

    @Test
    void createRedirect_toAPost_isCreatedAndAudited() throws Exception {
        storedPost("dest", "PUBLISHED");

        var created = json(send(post(REDIRECTS), admin(), redirectBody("/posts/" + slug("legacy"), path("dest")))
                .andExpect(status().isCreated()));

        assertThat(created.get("fromPath").asText()).isEqualTo(path("legacy"));
        assertThat(created.get("toPath").asText()).isEqualTo(path("dest"));
        assertThat(audits("redirect.created", created.get("id").asText()))
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.get("after").get("fromPath").asText()).isEqualTo(path("legacy"));
                    assertThat(entry.get("after").get("toPath").asText()).isEqualTo(path("dest"));
                });
        mvc.perform(get(PUBLIC + slug("legacy")))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().string("Location", PUBLIC + slug("dest")));
    }

    @Test
    void createRedirect_targetIsAnOldSlug_pointsToTheFinalTarget() throws Exception {
        var id = storedPost("chain-a", "PUBLISHED");
        changeSlug(id, "chain-b", 1).andExpect(status().isOk());

        createRedirect(path("chain-legacy"), path("chain-a"));

        assertThat(targetOf(path("chain-legacy"))).isEqualTo(path("chain-b"));
    }

    @Test
    void createRedirect_invalid_isValidationFailed() throws Exception {
        storedPost("valid-target", "PUBLISHED");
        var bodies = List.of(
                redirectBody("https://evil.example/", path("valid-target")),
                redirectBody(path("from"), "https://evil.example/posts/x/"),
                redirectBody(path("from"), path("no-such-post")),
                redirectBody("/posts/" + "a".repeat(100) + "/", path("valid-target")),
                mapper.createObjectNode().put("fromPath", path("from")));
        for (var body : bodies) {
            send(post(REDIRECTS), admin(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void createRedirect_withoutRedirectManage_isForbidden() throws Exception {
        storedPost("locked", "PUBLISHED");

        for (var token : forbidden()) {
            send(post(REDIRECTS), token, redirectBody(path("nope"), path("locked")))
                    .andExpect(status().isForbidden());
        }
        assertThat(targetOf(path("nope"))).isNull();
    }

    @Test
    void createRedirect_conflicts_areAnsweredByCode() throws Exception {
        storedPost("live", "PUBLISHED");
        storedPost("busy", "DRAFT");
        createRedirect(path("taken"), path("live"));

        send(post(REDIRECTS), admin(), redirectBody(path("taken"), path("live")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_EXISTS"));
        send(post(REDIRECTS), admin(), redirectBody(path("live"), path("live")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_LOOP"));
        send(post(REDIRECTS), admin(), redirectBody(path("busy"), path("live")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_FROM_IN_USE"));
    }

    // --- PUT /api/v1/admin/redirects/{id}

    @Test
    void updateRedirect_newTarget_isRetargetedAndAudited() throws Exception {
        storedPost("first-dest", "PUBLISHED");
        storedPost("second-dest", "PUBLISHED");
        var id = createRedirect(path("moving"), path("first-dest"));

        send(put(REDIRECTS + "/" + id), admin(), target(path("second-dest")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toPath").value(path("second-dest")));

        assertThat(targetOf(path("moving"))).isEqualTo(path("second-dest"));
        assertThat(audits("redirect.updated", id.toString())).singleElement().satisfies(entry -> {
            assertThat(entry.get("before").get("toPath").asText()).isEqualTo(path("first-dest"));
            assertThat(entry.get("after").get("toPath").asText()).isEqualTo(path("second-dest"));
        });
    }

    @Test
    void updateRedirect_invalidForbiddenUnknownOrLoop_isRefused() throws Exception {
        storedPost("anchor", "PUBLISHED");
        var id = createRedirect(path("edge"), path("anchor"));

        send(put(REDIRECTS + "/" + id), admin(), target("/elsewhere/"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        for (var token : forbidden()) {
            send(put(REDIRECTS + "/" + id), token, target(path("anchor"))).andExpect(status().isForbidden());
        }
        send(put(REDIRECTS + "/" + UUID.randomUUID()), admin(), target(path("anchor")))
                .andExpect(status().isNotFound());
        send(put(REDIRECTS + "/" + id), admin(), target(path("edge")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REDIRECT_LOOP"));
        assertThat(targetOf(path("edge"))).isEqualTo(path("anchor"));
    }

    // --- DELETE /api/v1/admin/redirects/{id}

    @Test
    void deleteRedirect_existing_isGoneAndAudited() throws Exception {
        storedPost("kept", "PUBLISHED");
        var id = createRedirect(path("dropped"), path("kept"));

        send(delete(REDIRECTS + "/" + id), admin(), null).andExpect(status().isNoContent());

        assertThat(targetOf(path("dropped"))).isNull();
        assertThat(audits("redirect.deleted", id.toString()))
                .singleElement()
                .satisfies(entry ->
                        assertThat(entry.get("before").get("fromPath").asText()).isEqualTo(path("dropped")));
        send(delete(REDIRECTS + "/" + id), admin(), null).andExpect(status().isNotFound());
    }

    @Test
    void deleteRedirect_withoutRedirectManage_isForbidden() throws Exception {
        storedPost("stays", "PUBLISHED");
        var id = createRedirect(path("stays-old"), path("stays"));

        for (var token : forbidden()) {
            send(delete(REDIRECTS + "/" + id), token, null).andExpect(status().isForbidden());
        }
        assertThat(targetOf(path("stays-old"))).isEqualTo(path("stays"));
    }
}
