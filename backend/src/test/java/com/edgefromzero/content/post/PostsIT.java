package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.event.EventEnvelope;
import com.edgefromzero.common.event.InProcessEvents;
import com.edgefromzero.content.facade.ContentDataExporter;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.SlugTakenException;
import com.edgefromzero.content.post.domain.Post;
import com.edgefromzero.content.post.domain.PostBody;
import com.edgefromzero.content.post.domain.PostContent;
import com.edgefromzero.content.post.infrastructure.PostAccountDeletion;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * CMS-01 against PostgreSQL (skipped without Docker): the four endpoints with their five cases, the constraints, the
 * version race, the Slug constraint, Authors through {@code MemberDirectory}, the account-deletion subscriber and the
 * exporter.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostsIT extends PostgresTestBase {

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
    private InProcessEvents events;

    @Autowired
    private PostStore store;

    @Autowired
    private ContentDataExporter exporter;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID admin;
    private UUID member;
    private String tag;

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

    private String token(UUID id, Role role) {
        return "Bearer " + tokens.of(id, true, true, Role.MEMBER, role);
    }

    private String ada() {
        return token(ada, Role.AUTHOR);
    }

    private String bob() {
        return token(bob, Role.AUTHOR);
    }

    private String admin() {
        return token(admin, Role.ADMIN);
    }

    private String member() {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private ObjectNode body(String title) {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", "<p onclick=\"x()\">Hello <strong>world</strong></p><script>alert(1)</script>");
        body.putArray("topics").add("Risk Management").add("risk management!").add("Python");
        return body;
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

    private JsonNode create(String token, JsonNode body) throws Exception {
        var response = send(post("/api/v1/posts"), token, body)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return mapper.readTree(response);
    }

    // --- POST /api/v1/posts

    @Test
    void createPost_author_isASanitizedDraftOfTheCaller() throws Exception {
        var created = create(ada(), body("Position Sizing " + tag));

        assertThat(created.get("slug").asText()).isEqualTo("position-sizing-" + tag);
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("bodyHtml").asText()).isEqualTo("<p>Hello <strong>world</strong></p>");
        assertThat(created.get("version").asLong()).isZero();
        assertThat(created.get("author").get("id").asText()).isEqualTo(ada.toString());
        assertThat(created.get("author").get("displayName").asText()).isEqualTo("Name ada");
        assertThat(created.get("topics")).hasSize(2);
        assertThat(created.get("topics").get(0).get("slug").asText()).isEqualTo("python");
        assertThat(created.get("topics").get(1).get("name").asText()).isEqualTo("Risk Management");
        var row = jdbc.queryForMap(
                "SELECT author_id, body_text, search_vector::text AS vector, created_by FROM content.posts WHERE id = ?",
                UUID.fromString(created.get("id").asText()));
        assertThat(row.get("author_id")).isEqualTo(ada);
        assertThat(row.get("body_text")).isEqualTo("Hello world");
        assertThat((String) row.get("vector")).contains("'posit':", "'world':");
        assertThat(row.get("created_by")).isEqualTo(ada.toString());
    }

    @Test
    void createPost_sameTitleTwice_getsSuffixAndSharesTopics() throws Exception {
        var title = "Clash " + tag;
        create(ada(), body(title));

        var second = create(bob(), body(title));

        assertThat(second.get("slug").asText()).isEqualTo("clash-" + tag + "-2");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.topics WHERE slug IN ('risk-management', 'python')",
                        Integer.class))
                .isEqualTo(2);
    }

    @Test
    void createPost_gotchaWithoutErrorText_isValidationFailed() throws Exception {
        var body = body("Gotcha " + tag).put("kind", "gotcha");

        send(post("/api/v1/posts"), ada(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void createPost_shortExcerptOrNoTopics_isValidationFailed() throws Exception {
        send(post("/api/v1/posts"), ada(), body("T " + tag).put("excerpt", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var noTopics = body("T " + tag);
        noTopics.putArray("topics");
        send(post("/api/v1/posts"), ada(), noTopics)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void createPost_coverOutsidePublicContent_isRefused() throws Exception {
        var body = body("Cover " + tag)
                .put("coverKey", "public/identity/avatars/2026/abc.png")
                .put("coverAlt", "Alt");

        send(post("/api/v1/posts"), ada(), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("STORAGE_KEY_INVALID"));
        var key = "public/content/2026/cover-" + tag + ".png";
        send(post("/api/v1/posts"), ada(), body.put("coverKey", key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO content.post_images (id, created_at, updated_at, created_by, updated_by, file_key, width,"
                        + " height, bytes) VALUES (?, ?, ?, 'it', 'it', ?, 1, 1, 1)",
                UUID.randomUUID(),
                now,
                now,
                key);
        var ok = create(ada(), body.put("coverKey", key));
        assertThat(ok.get("coverAlt").asText()).isEqualTo("Alt");
    }

    @Test
    void createPost_withoutPostWrite_isForbidden_withoutSecondFactor_isMfaRequired() throws Exception {
        send(post("/api/v1/posts"), member(), body("T " + tag))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(post("/api/v1/posts"), "Bearer " + tokens.of(ada, true, false, Role.MEMBER, Role.AUTHOR), body("T"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post("/api/v1/posts"), null, body("T")).andExpect(status().isUnauthorized());
    }

    @Test
    void insert_slugAlreadyStored_isSlugTakenThroughTheConstraint() {
        var content = PostContent.of("Race", EXCERPT, "article", null, null, null, null, null);
        var slug = "race-" + tag;
        var body = new PostBody("<p>x</p>", "x");
        store.insert(Post.draft(UUID.randomUUID(), ada, slug, content, body, Instant.now()), "it");

        assertThatThrownBy(() ->
                        store.insert(Post.draft(UUID.randomUUID(), bob, slug, content, body, Instant.now()), "it"))
                .isInstanceOf(SlugTakenException.class);
    }

    @Test
    void constraints_refuseRowsTheCodeWouldRefuse() {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, slug, title,"
                                + " excerpt, kind, body_html, body_text) VALUES (?, ?, ?, 'it', 'it', ?, 'T', ?,"
                                + " 'gotcha', '', '')",
                        id,
                        now,
                        now,
                        "c-" + tag,
                        EXCERPT))
                .hasMessageContaining("posts_gotcha_error_chk");
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, slug, title,"
                                + " excerpt, kind, body_html, body_text, cover_key) VALUES (?, ?, ?, 'it', 'it', ?, 'T',"
                                + " ?, 'article', '', '', 'public/content/x.png')",
                        id,
                        now,
                        now,
                        "c-" + tag,
                        EXCERPT))
                .hasMessageContaining("posts_cover_alt_chk");
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO content.posts (id, created_at, updated_at, created_by, updated_by, slug, title,"
                                + " excerpt, kind, body_html, body_text) VALUES (?, ?, ?, 'it', 'it', ?, 'T', 'short',"
                                + " 'article', '', '')",
                        id,
                        now,
                        now,
                        "c-" + tag))
                .hasMessageContaining("posts_excerpt_chk");
    }

    // --- PUT /api/v1/posts/{id}

    @Test
    void editPost_own_replacesFieldsAndFollowsTheTitle() throws Exception {
        var created = create(ada(), body("Before " + tag));
        var edit = body("After " + tag)
                .put("kind", "gotcha")
                .put("errorText", "ValueError: x")
                .put("youtubeId", "dQw4w9WgXcQ")
                .put("repoRef", "v1.2.0")
                .put("version", 0);
        edit.putArray("topics").add("Errors");

        send(put("/api/v1/posts/" + created.get("id").asText()), ada(), edit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("after-" + tag))
                .andExpect(jsonPath("$.kind").value("gotcha"))
                .andExpect(jsonPath("$.errorText").value("ValueError: x"))
                .andExpect(jsonPath("$.topics.length()").value(1))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void editPost_anotherAuthorsOrUnknownPost_isNotFound_publisherMayEdit() throws Exception {
        var created = create(ada(), body("Owned " + tag));
        var path = "/api/v1/posts/" + created.get("id").asText();
        var edit = body("Taken " + tag).put("version", 0);

        send(put(path), bob(), edit)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        send(put("/api/v1/posts/" + UUID.randomUUID()), ada(), edit).andExpect(status().isNotFound());
        send(put(path), member(), edit).andExpect(status().isForbidden());
        send(put(path), admin(), edit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author.id").value(ada.toString()));
    }

    @Test
    void editPost_invalidOrStale_isValidationFailedOrVersionConflict() throws Exception {
        var created = create(ada(), body("Stale " + tag));
        var path = "/api/v1/posts/" + created.get("id").asText();

        send(put(path), ada(), body("Stale " + tag).put("version", 0).put("youtubeId", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(path), ada(), body("Stale " + tag)).andExpect(status().isBadRequest());
        send(put(path), ada(), body("Stale one " + tag).put("version", 0)).andExpect(status().isOk());
        send(put(path), ada(), body("Stale two " + tag).put("version", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_VERSION_CONFLICT"));
    }

    @Test
    void editPost_twoEditsWithOneVersion_oneWinsOneConflicts() throws Exception {
        var created = create(ada(), body("Race " + tag));
        var path = "/api/v1/posts/" + created.get("id").asText();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (var title : List.of("Race left " + tag, "Race right " + tag)) {
                var edit = body(title).put("version", 0);
                calls.add(() -> {
                    start.await();
                    return send(put(path), ada(), edit)
                            .andReturn()
                            .getResponse()
                            .getStatus();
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
        assertThat(jdbc.queryForObject(
                        "SELECT version FROM content.posts WHERE id = ?",
                        Long.class,
                        UUID.fromString(created.get("id").asText())))
                .isEqualTo(1);
    }

    // --- GET /api/v1/posts/{id}

    @Test
    void findPost_ownOrPublisher_elseNotFoundOrForbidden() throws Exception {
        var created = create(ada(), body("Find " + tag));
        var path = "/api/v1/posts/" + created.get("id").asText();

        send(get(path), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bodyHtml").value("<p>Hello <strong>world</strong></p>"));
        send(get(path), admin(), null).andExpect(status().isOk());
        send(get(path), bob(), null).andExpect(status().isNotFound());
        send(get("/api/v1/posts/" + UUID.randomUUID()), ada(), null).andExpect(status().isNotFound());
        send(get(path), member(), null).andExpect(status().isForbidden());
        send(get("/api/v1/posts/not-a-uuid"), ada(), null).andExpect(status().isBadRequest());
    }

    // --- GET /api/v1/posts

    @Test
    void searchStaffPosts_mineAndAll_withFilters() throws Exception {
        create(ada(), body("Alpha " + tag));
        create(ada(), body("Beta " + tag));
        create(bob(), body("Alpha bob " + tag));

        send(get("/api/v1/posts"), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.items[0].title").value("Beta " + tag))
                .andExpect(jsonPath("$.items[0].bodyHtml").doesNotExist())
                .andExpect(jsonPath("$.items[0].topics.length()").value(2));
        send(get("/api/v1/posts").param("scope", "all").param("q", "ALPHA BOB " + tag.toUpperCase()), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].author.id").value(bob.toString()));
        send(get("/api/v1/posts").param("scope", "all").param("status", "DRAFT").param("q", tag), admin(), null)
                .andExpect(jsonPath("$.total").value(3));
        send(get("/api/v1/posts").param("status", "PUBLISHED"), ada(), null)
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void searchStaffPosts_badParametersOrScope_areRefused() throws Exception {
        send(get("/api/v1/posts").param("size", "101"), ada(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get("/api/v1/posts").param("status", "LIVE"), ada(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get("/api/v1/posts").param("scope", "all"), ada(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get("/api/v1/posts"), member(), null).andExpect(status().isForbidden());
    }

    @Test
    void searchStaffPosts_deletedAuthor_showsNoAuthor() throws Exception {
        create(ada(), body("Gone " + tag));
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", ada);

        send(get("/api/v1/posts").param("scope", "all").param("q", "Gone " + tag), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].author").isEmpty());
    }

    // --- content.account-deletion and the exporter

    private EventEnvelope deleted(UUID user) {
        var payload = mapper.createObjectNode().put("userId", user.toString());
        return new EventEnvelope(UUID.randomUUID(), "identity.user.deleted", 1, Instant.now(), "identity", payload);
    }

    private long postsOf(UUID user) {
        return jdbc.queryForObject("SELECT count(*) FROM content.posts WHERE author_id = ?", Long.class, user);
    }

    @Test
    void accountDeletion_keepsThePostsWithoutAuthor_once() throws Exception {
        var created = create(ada(), body("Kept " + tag));
        create(bob(), body("Other " + tag));
        var event = deleted(ada);

        events.deliverTo(PostAccountDeletion.NAME, event);
        create(ada(), body("Written after " + tag)); // the inbox row blocks a rerun of the same event
        events.deliverTo(PostAccountDeletion.NAME, event);

        assertThat(postsOf(ada)).isEqualTo(1);
        assertThat(postsOf(bob)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT author_id IS NULL FROM content.posts WHERE id = ?",
                        Boolean.class,
                        UUID.fromString(created.get("id").asText())))
                .isTrue();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.inbox_events WHERE event_id = ? AND subscriber = ?",
                        Integer.class,
                        event.eventId(),
                        PostAccountDeletion.NAME))
                .isEqualTo(1);
        send(get("/api/v1/posts/" + created.get("id").asText()), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author").isEmpty());
    }

    @Test
    void exporter_listsTheMembersPostsWithBody() throws Exception {
        create(ada(), body("Export " + tag));
        create(bob(), body("Not mine " + tag));

        var data = (Map<?, ?>) exporter.export(ada).data();

        assertThat((List<?>) data.get("posts"))
                .singleElement()
                .isInstanceOfSatisfying(PostStore.ExportedPost.class, post -> {
                    assertThat(post.title()).isEqualTo("Export " + tag);
                    assertThat(post.bodyHtml()).contains("Hello");
                    assertThat(post.createdAt()).isNotNull();
                });
        assertThat(mapper.writeValueAsString(data)).contains("\"posts\"", "Export " + tag);
    }
}
