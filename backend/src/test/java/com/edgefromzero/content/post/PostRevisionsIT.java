package com.edgefromzero.content.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.content.post.application.PostExport;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.domain.PostRevision;
import com.edgefromzero.content.post.domain.RevisionReason;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Instant;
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
 * CMS-03 against PostgreSQL (skipped without Docker): the Revisions written by submit and live edits, the three
 * endpoints with their five cases, the Review comment, the last published Revision and the data export.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostRevisionsIT extends PostgresTestBase {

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
    private PostRevisions revisions;

    @Autowired
    private PostExport export;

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

    private String ada() {
        return "Bearer " + tokens.of(ada, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String bob() {
        return "Bearer " + tokens.of(bob, true, true, Role.MEMBER, Role.AUTHOR);
    }

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String member() {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private ObjectNode body(String title, String html, long version) {
        var body = mapper.createObjectNode()
                .put("title", title)
                .put("excerpt", EXCERPT)
                .put("kind", "article")
                .put("bodyHtml", html);
        body.putArray("topics").add("Risk");
        if (version >= 0) {
            body.put("version", version);
        }
        return body;
    }

    private ObjectNode version(long version) {
        return mapper.createObjectNode().put("version", version);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        request.header("Authorization", token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private UUID draft(String title) throws Exception {
        var created = json(send(post("/api/v1/posts"), ada(), body(title + " " + tag, "<p>First body</p>", -1))
                .andExpect(status().isCreated()));
        return UUID.fromString(created.get("id").asText());
    }

    private long versionOf(UUID id) {
        return jdbc.queryForObject("SELECT version FROM content.posts WHERE id = ?", Long.class, id);
    }

    private void edit(UUID id, String title, String html) throws Exception {
        send(put("/api/v1/posts/" + id), ada(), body(title + " " + tag, html, versionOf(id)))
                .andExpect(status().isOk());
    }

    private void act(UUID id, String action, String token, JsonNode body) throws Exception {
        send(post("/api/v1/posts/" + id + "/" + action), token, body).andExpect(status().isOk());
    }

    private static String revisionsPath(UUID id) {
        return "/api/v1/posts/" + id + "/revisions";
    }

    private List<String> reasons(UUID id) {
        return jdbc.queryForList(
                "SELECT reason FROM content.post_revisions WHERE post_id = ? ORDER BY number", String.class, id);
    }

    // --- the hook

    @Test
    void submitAndLiveEdits_writeRevisions_plainDraftEditsDoNot() throws Exception {
        var id = draft("Hooked");
        edit(id, "Hooked", "<p>Draft edit</p>");
        assertThat(reasons(id)).isEmpty();

        act(id, "submit", ada(), null);
        act(id, "approve", admin(), null);
        edit(id, "Hooked live", "<p>Live edit<script>x()</script></p>");

        assertThat(reasons(id)).containsExactly("SUBMIT", "EDIT_PUBLISHED");
        var row = jdbc.queryForMap(
                "SELECT number, title, excerpt, body_html, created_by, created_at FROM content.post_revisions"
                        + " WHERE post_id = ? AND number = 2",
                id);
        assertThat(row.get("title")).isEqualTo("Hooked live " + tag);
        assertThat(row.get("excerpt")).isEqualTo(EXCERPT);
        assertThat(row.get("body_html")).isEqualTo("<p>Live edit</p>");
        assertThat(row.get("created_by")).isEqualTo(ada.toString());
        assertThat(row.get("created_at"))
                .isEqualTo(jdbc.queryForObject(
                        "SELECT updated_content_at FROM content.posts WHERE id = ?", Timestamp.class, id));
        assertThat(jdbc.queryForObject(
                        "SELECT body_html FROM content.post_revisions WHERE post_id = ? AND number = 1",
                        String.class,
                        id))
                .isEqualTo("<p>Draft edit</p>");
    }

    // --- GET /api/v1/posts/{id}/revisions

    @Test
    void listPostRevisions_ownPost_isPagedNewestFirstWithWho() throws Exception {
        var id = draft("Listed");
        act(id, "submit", ada(), null);
        act(id, "approve", admin(), null);
        edit(id, "Listed two", "<p>Two</p>");
        edit(id, "Listed three", "<p>Three</p>");

        send(get(revisionsPath(id)).param("page", "0").param("size", "2"), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].number").value(3))
                .andExpect(jsonPath("$.items[0].reason").value("EDIT_PUBLISHED"))
                .andExpect(jsonPath("$.items[0].title").value("Listed three " + tag))
                .andExpect(jsonPath("$.items[0].createdBy.id").value(ada.toString()))
                .andExpect(jsonPath("$.items[0].hasReviewComment").value(false))
                .andExpect(jsonPath("$.items[1].number").value(2));
        send(get(revisionsPath(id)).param("page", "1").param("size", "2"), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(1))
                .andExpect(jsonPath("$.items[0].reason").value("SUBMIT"));
    }

    @Test
    void listPostRevisions_refusals() throws Exception {
        var id = draft("Refused list");

        send(get(revisionsPath(id)), bob(), null).andExpect(status().isNotFound());
        send(get(revisionsPath(UUID.randomUUID())), ada(), null).andExpect(status().isNotFound());
        send(get(revisionsPath(id)), member(), null).andExpect(status().isForbidden());
        send(get(revisionsPath(id)).param("size", "101"), ada(), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // --- GET /api/v1/posts/{id}/revisions/{number}

    @Test
    void viewPostRevision_known_hasTheBody_elseNotFound() throws Exception {
        var id = draft("Viewed");
        act(id, "submit", ada(), null);

        send(get(revisionsPath(id) + "/1"), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.reason").value("SUBMIT"))
                .andExpect(jsonPath("$.title").value("Viewed " + tag))
                .andExpect(jsonPath("$.excerpt").value(EXCERPT))
                .andExpect(jsonPath("$.bodyHtml").value("<p>First body</p>"))
                .andExpect(jsonPath("$.reviewComment").doesNotExist())
                .andExpect(jsonPath("$.createdBy.handle").exists());
        send(get(revisionsPath(id) + "/2"), ada(), null).andExpect(status().isNotFound());
        send(get(revisionsPath(id) + "/1"), bob(), null).andExpect(status().isNotFound());
        send(get(revisionsPath(id) + "/1"), member(), null).andExpect(status().isForbidden());
        send(get(revisionsPath(id) + "/one"), ada(), null).andExpect(status().isBadRequest());
    }

    // --- POST /api/v1/posts/{id}/revisions/{number}/restore

    @Test
    void restorePostRevision_draft_copiesTheRevisionAsANewChange() throws Exception {
        var id = draft("Restored");
        act(id, "submit", ada(), null);
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "Rework it"));
        edit(id, "Restored reworked", "<p>Reworked</p>");

        send(post(revisionsPath(id) + "/1/restore"), ada(), version(versionOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Restored " + tag))
                .andExpect(jsonPath("$.bodyHtml").value("<p>First body</p>"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.slug").value("restored-" + tag))
                .andExpect(jsonPath("$.topics[0].name").value("Risk"))
                .andExpect(jsonPath("$.updatedContentAt").doesNotExist());

        assertThat(reasons(id)).containsExactly("SUBMIT", "RESTORE");
    }

    @Test
    void restorePostRevision_published_isALiveEditAndTheLastPublishedRevision() throws Exception {
        var id = draft("Live restore");
        act(id, "submit", ada(), null);
        act(id, "approve", admin(), null);
        edit(id, "Live restore changed", "<p>Changed</p>");

        send(post(revisionsPath(id) + "/1/restore"), admin(), version(versionOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.title").value("Live restore " + tag))
                .andExpect(jsonPath("$.slug").value("live-restore-" + tag))
                .andExpect(jsonPath("$.updatedContentAt").exists());

        assertThat(reasons(id)).containsExactly("SUBMIT", "EDIT_PUBLISHED", "RESTORE");
        assertThat(revisions.lastPublished(id)).get().satisfies(revision -> {
            assertThat(revision.number()).isEqualTo(3);
            assertThat(revision.reason()).isEqualTo(RevisionReason.RESTORE);
            assertThat(revision.createdBy()).isEqualTo(admin.toString());
        });
    }

    @Test
    void restorePostRevision_refusals() throws Exception {
        var id = draft("Restore refused");
        act(id, "submit", ada(), null);
        var path = revisionsPath(id) + "/1/restore";

        send(post(path), ada(), version(versionOf(id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_NOT_EDITABLE"));
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "No"));
        send(post(path), ada(), version(0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POST_VERSION_CONFLICT"));
        send(post(path), bob(), version(versionOf(id))).andExpect(status().isNotFound());
        send(post(revisionsPath(id) + "/9/restore"), ada(), version(versionOf(id)))
                .andExpect(status().isNotFound());
        send(post(path), member(), version(versionOf(id))).andExpect(status().isForbidden());
        send(post(path), ada(), mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(reasons(id)).containsExactly("SUBMIT");
    }

    // --- the Review comment

    @Test
    void sendBack_storesTheCommentOnTheNewestSubmitRevision_andThePostShowsItWhileDraft() throws Exception {
        var id = draft("Commented");
        act(id, "submit", ada(), null);
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "Too short"));
        act(id, "submit", ada(), null);
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "Still too short"));

        assertThat(jdbc.queryForList(
                        "SELECT review_comment FROM content.post_revisions WHERE post_id = ? ORDER BY number",
                        String.class,
                        id))
                .containsExactly("Too short", "Still too short");
        send(get("/api/v1/posts/" + id), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewComment").value("Still too short"));
        send(get(revisionsPath(id)), ada(), null)
                .andExpect(jsonPath("$.items[0].hasReviewComment").value(true));
        send(get(revisionsPath(id) + "/2"), ada(), null)
                .andExpect(jsonPath("$.reviewComment").value("Still too short"));

        send(post("/api/v1/posts/" + id + "/submit"), ada(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewComment").doesNotExist());
    }

    // --- PostRevisions.lastPublished (for ADM-07)

    @Test
    void lastPublished_staysTheRevisionThatWasLive() throws Exception {
        var id = draft("Last live");
        assertThat(revisions.lastPublished(id)).isEmpty();
        act(id, "submit", ada(), null);
        assertThat(revisions.lastPublished(id)).isEmpty();

        act(id, "approve", admin(), null);
        assertThat(revisions.lastPublished(id)).map(PostRevision::number).contains(1);

        edit(id, "Last live edited", "<p>Live two</p>");
        assertThat(revisions.lastPublished(id)).map(PostRevision::number).contains(2);

        act(id, "unpublish", admin(), null);
        edit(id, "Last live draft", "<p>Offline</p>");
        act(id, "submit", ada(), null);
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "Not yet"));
        act(id, "submit", ada(), null);
        // A PREVIEW Revision (CMS-15 writes them) is never the answer, even when written before the Post was live.
        var earlier = Timestamp.from(Instant.now().minusSeconds(3600));
        jdbc.update(
                "INSERT INTO content.post_revisions (id, created_at, updated_at, created_by, updated_by, post_id, number,"
                        + " title, excerpt, body_html, reason) VALUES (?, ?, ?, 'it', 'it', ?, 5, 'Preview', ?,"
                        + " '<p>p</p>', 'PREVIEW')",
                UUID.randomUUID(),
                earlier,
                earlier,
                id,
                EXCERPT);

        assertThat(reasons(id)).containsExactly("SUBMIT", "EDIT_PUBLISHED", "SUBMIT", "SUBMIT", "PREVIEW");
        assertThat(revisions.lastPublished(id)).get().satisfies(revision -> {
            assertThat(revision.number()).isEqualTo(2);
            assertThat(revision.title()).isEqualTo("Last live edited " + tag);
            assertThat(revision.bodyHtml()).isEqualTo("<p>Live two</p>");
        });
        assertThat(revisions.latestNumber(id)).isEqualTo(5);
        assertThat(revisions.find(id, 5)).map(PostRevision::reason).contains(RevisionReason.PREVIEW);
        assertThat(revisions.latestNumber(UUID.randomUUID())).isZero();
    }

    @Test
    void lastPublished_neverPublishedPreviewOnly_isEmpty() throws Exception {
        var id = draft("Preview only");
        jdbc.update(
                "INSERT INTO content.post_revisions (id, created_at, updated_at, created_by, updated_by, post_id, number,"
                        + " title, excerpt, body_html, reason) VALUES (?, ?, ?, 'it', 'it', ?, 1, 'Preview', ?,"
                        + " '<p>p</p>', 'PREVIEW')",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                id,
                EXCERPT);

        assertThat(revisions.lastPublished(id)).isEmpty();
        assertThat(revisions.latestNumber(id)).isEqualTo(1);
    }

    // --- data export (decision 33)

    @Test
    void export_listsTheRevisionsWithTheirPost() throws Exception {
        var id = draft("Exported");
        act(id, "submit", ada(), null);
        act(id, "send-back", admin(), mapper.createObjectNode().put("comment", "Export me"));

        var exported = export.postsOf(ada).stream()
                .filter(post -> post.id().equals(id))
                .findFirst()
                .orElseThrow();

        assertThat(exported.revisions()).singleElement().satisfies(revision -> {
            assertThat(revision.number()).isEqualTo(1);
            assertThat(revision.reason()).isEqualTo(RevisionReason.SUBMIT);
            assertThat(revision.reviewComment()).isEqualTo("Export me");
        });
        assertThat(export.postsOf(bob)).isEmpty();
    }
}
