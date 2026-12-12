package com.edgefromzero.content.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.UUID;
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
 * ADM-07 against PostgreSQL (skipped without Docker): the queue's contents and order, the item with its base Revision,
 * and the refusals. Other test classes share the database and may leave Posts in review, so the queue is read in one
 * page of 100 and only this run's Posts (by their tag) are looked at; their submissions are moved into the year 2000 so
 * they lead the queue.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class ReviewQueueIT extends PostgresTestBase {

    private static final String QUEUE = "/api/v1/admin/review-queue";
    private static final String EXCERPT = "An excerpt that is long enough to pass the fifty character rule.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    private TestTokens tokens;
    private UUID ada;
    private UUID admin;
    private UUID mod;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
        mod = account("mod", Role.MEMBER, Role.MODERATOR);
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

    private ObjectNode body(String title, String html, long version) {
        var body = mapper.createObjectNode()
                .put("title", title + " " + tag)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", html);
        body.putArray("topics").add("Risk");
        if (version >= 0) {
            body.put("version", version);
        }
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

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private UUID draft(String title) throws Exception {
        var created = json(send(post("/api/v1/posts"), ada(), body(title, "<p>First body</p>", -1))
                .andExpect(status().isCreated()));
        return UUID.fromString(created.get("id").asText());
    }

    private long versionOf(UUID id) {
        return jdbc.queryForObject("SELECT version FROM content.posts WHERE id = ?", Long.class, id);
    }

    private void edit(UUID id, String title, String html) throws Exception {
        send(put("/api/v1/posts/" + id), ada(), body(title, html, versionOf(id)))
                .andExpect(status().isOk());
    }

    private void act(UUID id, String action, JsonNode body) throws Exception {
        send(post("/api/v1/posts/" + id + "/" + action), action.equals("submit") ? ada() : admin(), body)
                .andExpect(status().isOk());
    }

    /** Submits the Post and moves the new SUBMIT Revision to {@code 2000-01-01 + minute} minutes. */
    private UUID submitted(String title, int minute) throws Exception {
        var id = draft(title);
        act(id, "submit", null);
        backdateNewestSubmit(id, minute);
        return id;
    }

    private void backdateNewestSubmit(UUID id, int minute) {
        jdbc.update(
                "UPDATE content.post_revisions SET created_at = ? WHERE post_id = ? AND number = (SELECT max(number)"
                        + " FROM content.post_revisions WHERE post_id = ? AND reason = 'SUBMIT')",
                Timestamp.from(Instant.parse("2000-01-01T00:00:00Z").plusSeconds(60L * minute)),
                id,
                id);
    }

    /** This run's Posts in the queue's first page of 100, in the queue's order. */
    private List<String> ours() throws Exception {
        var page = json(send(get(QUEUE).param("size", "100"), admin(), null).andExpect(status().isOk()));
        var titles = new ArrayList<String>();
        page.get("items").forEach(item -> {
            var title = item.get("title").asText();
            if (title.endsWith(" " + tag)) {
                titles.add(title.substring(0, title.length() - tag.length() - 1));
            }
        });
        return titles;
    }

    // --- GET /api/v1/admin/review-queue

    @Test
    void listReviewQueue_holdsOnlyPostsInReview_oldestSubmissionFirst() throws Exception {
        var late = submitted("Late", 30);
        submitted("Early", 10);
        var middle = submitted("Middle", 20);
        draft("Draft only");
        var published = submitted("Published", 5);
        act(published, "approve", null);

        assertThat(ours()).containsExactly("Early", "Middle", "Late");

        // A post leaves the queue as soon as it is approved, scheduled or sent back.
        act(
                late,
                "approve",
                mapper.createObjectNode()
                        .put("publishAt", Instant.now().plusSeconds(86_400).toString()));
        act(middle, "send-back", mapper.createObjectNode().put("comment", "Rework it"));
        assertThat(ours()).containsExactly("Early");
    }

    @Test
    void listReviewQueue_item_hasTheAuthorTheNewestSubmissionAndTheRepublicationFlag() throws Exception {
        var id = submitted("Item", 1);
        act(id, "approve", null);
        act(id, "unpublish", null);
        act(id, "submit", null);
        backdateNewestSubmit(id, 2);

        var page = json(send(get(QUEUE).param("size", "100"), admin(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(100)));
        assertThat(page.get("total").asLong()).isPositive();
        var item = findItem(page, id);
        assertThat(item.get("kind").asText()).isEqualTo("article");
        assertThat(item.get("excerpt").asText()).isEqualTo(EXCERPT);
        assertThat(item.get("author").get("id").asText()).isEqualTo(ada.toString());
        assertThat(item.get("revisionNumber").asInt()).isEqualTo(2);
        assertThat(item.get("submittedAt").asText()).isEqualTo("2000-01-01T00:02:00Z");
        assertThat(item.get("republication").asBoolean()).isTrue();
    }

    private static JsonNode findItem(JsonNode page, UUID id) {
        for (var item : page.get("items")) {
            if (item.get("id").asText().equals(id.toString())) {
                return item;
            }
        }
        throw new AssertionError("Post " + id + " is not in the queue's first page");
    }

    @Test
    void listReviewQueue_paged() throws Exception {
        submitted("Page", 0);
        submitted("Page", 0);

        send(get(QUEUE).param("page", "0").param("size", "1"), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.size").value(1));
        var total = json(send(get(QUEUE), admin(), null)
                        .andExpect(jsonPath("$.size").value(25)))
                .get("total")
                .asLong();
        assertThat(total).isGreaterThanOrEqualTo(2);
    }

    @Test
    void listReviewQueue_refusals() throws Exception {
        send(get(QUEUE).param("size", "101"), admin(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(QUEUE).param("page", "-1"), admin(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(get(QUEUE).param("size", "many"), admin(), null).andExpect(status().isBadRequest());
        send(get(QUEUE), ada(), null).andExpect(status().isForbidden());
        send(get(QUEUE), "Bearer " + tokens.of(mod, true, true, Role.MEMBER, Role.MODERATOR), null)
                .andExpect(status().isForbidden());
        send(get(QUEUE), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN), null)
                .andExpect(status().isForbidden());
        send(get(QUEUE), null, null).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/admin/review-queue/{postId}

    @Test
    void viewReviewItem_neverPublished_hasNoBase() throws Exception {
        var id = submitted("Fresh", 3);

        send(get(QUEUE + "/" + id), admin(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.post.id").value(id.toString()))
                .andExpect(jsonPath("$.post.title").value("Fresh " + tag))
                .andExpect(jsonPath("$.post.excerpt").value(EXCERPT))
                .andExpect(jsonPath("$.post.kind").value("article"))
                .andExpect(jsonPath("$.post.bodyHtml").value("<p>First body</p>"))
                .andExpect(jsonPath("$.post.topics[0].name").value("Risk"))
                .andExpect(jsonPath("$.post.author.id").value(ada.toString()))
                .andExpect(jsonPath("$.post.revisionNumber").value(1))
                .andExpect(jsonPath("$.post.submittedAt").value("2000-01-01T00:03:00Z"))
                .andExpect(jsonPath("$.post.version").value(versionOf(id)))
                .andExpect(jsonPath("$.base").doesNotExist());
    }

    @Test
    void viewReviewItem_republished_baseIsTheLiveEditNotTheDraftsEarlierRevisions() throws Exception {
        // CMS-03's hand-over: published once, edited live, unpublished, edited and submitted again.
        var id = draft("Again");
        act(id, "submit", null); // Revision 1 (SUBMIT), then live
        act(id, "approve", null);
        edit(id, "Again live", "<p>Live edit</p>"); // Revision 2 (EDIT_PUBLISHED)
        act(id, "unpublish", null);
        edit(id, "Again offline", "<p>Offline edit</p>"); // a Draft edit: no Revision
        act(id, "submit", null); // Revision 3 (SUBMIT)

        send(get(QUEUE + "/" + id), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.post.title").value("Again offline " + tag))
                .andExpect(jsonPath("$.post.bodyHtml").value("<p>Offline edit</p>"))
                .andExpect(jsonPath("$.post.revisionNumber").value(3))
                .andExpect(jsonPath("$.base.revisionNumber").value(2))
                .andExpect(jsonPath("$.base.title").value("Again live " + tag))
                .andExpect(jsonPath("$.base.excerpt").value(EXCERPT))
                .andExpect(jsonPath("$.base.bodyHtml").value("<p>Live edit</p>"))
                .andExpect(jsonPath("$.base.createdAt").exists());
    }

    @Test
    void viewReviewItem_refusals() throws Exception {
        var id = submitted("Refused item", 4);
        var other = draft("Not in review");

        send(get(QUEUE + "/" + other), admin(), null).andExpect(status().isNotFound());
        send(get(QUEUE + "/" + UUID.randomUUID()), admin(), null).andExpect(status().isNotFound());
        send(get(QUEUE + "/" + id), ada(), null).andExpect(status().isForbidden());
        send(get(QUEUE + "/" + id), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN), null)
                .andExpect(status().isForbidden());
        send(get(QUEUE + "/not-an-id"), admin(), null).andExpect(status().isBadRequest());

        // Another Administrator acted first: the CMS-02 action is a conflict and the item is gone from the queue.
        act(id, "approve", null);
        send(
                        post("/api/v1/posts/" + id + "/send-back"),
                        admin(),
                        mapper.createObjectNode().put("comment", "Late"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_TRANSITION_INVALID"));
        send(get(QUEUE + "/" + id), admin(), null).andExpect(status().isNotFound());
    }
}
