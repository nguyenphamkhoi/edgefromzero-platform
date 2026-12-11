package com.edgefromzero.content.preview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.content.post.application.PostRevisions;
import com.edgefromzero.content.post.application.PostStore;
import com.edgefromzero.content.post.application.ReadPublicPosts;
import com.edgefromzero.content.preview.application.PreviewErrorCode;
import com.edgefromzero.content.preview.application.PreviewTokenStore;
import com.edgefromzero.content.preview.application.ReadPostPreview;
import com.edgefromzero.content.preview.domain.PreviewToken;
import com.edgefromzero.content.topic.application.TopicStore;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.facade.MemberDirectory;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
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
 * CMS-15 against PostgreSQL (skipped without Docker): issuing a Preview link (the stored hash, the pinned Revision, the
 * replacement, the audit entry), reading it without signing in (headers, the one {@code 404}, expiry, later edits) and
 * the endpoints' five cases.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PostPreviewsIT extends PostgresTestBase {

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
    private PreviewTokenStore tokenStore;

    @Autowired
    private PostStore postStore;

    @Autowired
    private TopicStore topicStore;

    @Autowired
    private MemberDirectory members;

    @Autowired
    private ReadPublicPosts publicPosts;

    @Autowired
    private Clock clock;

    private TestTokens tokens;
    private UUID ada;
    private UUID bob;
    private UUID admin;
    private UUID moderator;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
        ada = account("ada", Role.MEMBER, Role.AUTHOR);
        bob = account("bob", Role.MEMBER, Role.AUTHOR);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
        moderator = account("mod", Role.MEMBER, Role.MODERATOR);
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

    private String moderator() {
        return "Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR);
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

    private UUID draft(String title, String html) throws Exception {
        var created = json(send(post("/api/v1/posts"), ada(), body(title + " " + tag, html, -1))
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

    private void act(UUID id, String action, String token) throws Exception {
        send(post("/api/v1/posts/" + id + "/" + action), token, null).andExpect(status().isOk());
    }

    private ResultActions share(UUID id, String token) throws Exception {
        return send(post("/api/v1/posts/" + id + "/preview-links"), token, null);
    }

    /** Issues a link as {@code token} and returns the raw token of its fragment. */
    private String shared(UUID id, String token) throws Exception {
        var link = json(share(id, token).andExpect(status().isCreated()));
        var url = link.get("url").asText();
        return url.substring(url.indexOf("#token=") + "#token=".length());
    }

    private ResultActions read(String token) throws Exception {
        return send(
                post("/api/v1/public/preview"), null, mapper.createObjectNode().put("token", token));
    }

    private List<String> reasons(UUID id) {
        return jdbc.queryForList(
                "SELECT reason FROM content.post_revisions WHERE post_id = ? ORDER BY number", String.class, id);
    }

    // --- issue

    @Test
    void sharePostPreview_ownDraft_is201WithAFragmentLinkAndStoresOnlyTheHash() throws Exception {
        var id = draft("Shared", "<p>Body</p>");
        var before = clock.instant();

        var link = json(share(id, ada())
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.revisionNumber").value(1)));

        var url = link.get("url").asText();
        assertThat(url).matches("http://localhost:5183/preview#token=[A-Za-z0-9_-]{43}");
        var raw = url.substring(url.indexOf("#token=") + "#token=".length());
        var row = jdbc.queryForMap(
                "SELECT token_hash, revision_number, expires_at, created_at FROM content.preview_tokens"
                        + " WHERE post_id = ?",
                id);
        assertThat(row.get("token_hash")).isEqualTo(PreviewToken.hash(raw));
        assertThat(row.get("revision_number")).isEqualTo(1);
        var expires = ((Timestamp) row.get("expires_at")).toInstant();
        assertThat(expires)
                .isEqualTo(((Timestamp) row.get("created_at")).toInstant().plus(Duration.ofDays(7)));
        assertThat(expires).isAfterOrEqualTo(before.plus(Duration.ofDays(7)).minusSeconds(1));
        assertThat(Instant.parse(link.get("expiresAt").asText())).isEqualTo(expires);
        assertThat(reasons(id)).containsExactly("PREVIEW");

        var audit = jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = 'content.audit.recorded'"
                        + " AND payload->>'action' = 'post.preview-shared' AND payload->>'targetId' = ?",
                String.class,
                id.toString());
        assertThat(audit).singleElement().satisfies(payload -> {
            var entry = mapper.readTree(payload);
            assertThat(entry.get("targetType").asText()).isEqualTo("post");
            assertThat(entry.get("actorId").asText()).isEqualTo(ada.toString());
            assertThat(entry.get("after").get("revisionNumber").asInt()).isEqualTo(1);
            assertThat(entry.get("after").get("expiresAt").asText())
                    .isEqualTo(link.get("expiresAt").asText());
            assertThat(payload).doesNotContain(raw).doesNotContain(PreviewToken.hash(raw));
        });
    }

    @Test
    void sharePostPreview_postInReview_reusesTheSubmitRevision_andPreviewIsNeverLastPublished() throws Exception {
        var id = draft("Reviewed", "<p>Body</p>");
        act(id, "submit", ada());

        assertThat(json(share(id, ada()).andExpect(status().isCreated()))
                        .get("revisionNumber")
                        .asInt())
                .isEqualTo(1);
        assertThat(reasons(id)).containsExactly("SUBMIT");

        act(id, "approve", admin());
        act(id, "unpublish", admin());
        edit(id, "Reviewed draft", "<p>Changed after unpublishing</p>");
        assertThat(json(share(id, admin()).andExpect(status().isCreated()))
                        .get("revisionNumber")
                        .asInt())
                .isEqualTo(2);

        assertThat(reasons(id)).containsExactly("SUBMIT", "PREVIEW");
        assertThat(revisions.latestNumber(id)).isEqualTo(2);
        assertThat(revisions.lastPublished(id))
                .hasValueSatisfying(revision -> assertThat(revision.number()).isEqualTo(1));
    }

    @Test
    void sharePostPreview_anotherAuthorsPost_is404_unknownPost_is404() throws Exception {
        var id = draft("Mine", "<p>Body</p>");

        share(id, bob())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        share(UUID.randomUUID(), ada()).andExpect(status().isNotFound());

        assertThat(reasons(id)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.preview_tokens WHERE post_id = ?", Integer.class, id))
                .isZero();
    }

    @Test
    void sharePostPreview_moderatorOrGuest_isRefused_badId_is400() throws Exception {
        var id = draft("Guarded", "<p>Body</p>");

        share(id, moderator())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        share(id, null).andExpect(status().isUnauthorized());
        var noMfa = "Bearer " + tokens.of(ada, true, false, Role.MEMBER, Role.AUTHOR);
        share(id, noMfa)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(post("/api/v1/posts/not-a-uuid/preview-links"), ada(), null).andExpect(status().isBadRequest());
    }

    // --- read

    @Test
    void readPostPreview_validToken_isThePinnedRevisionWithHeaders_twice() throws Exception {
        var id = draft("Readable", "<p>Body<script>alert(1)</script></p><h2>Part</h2>");
        var token = shared(id, ada());

        for (int i = 0; i < 2; i++) {
            read(token)
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(header().string("Referrer-Policy", "no-referrer"))
                    .andExpect(jsonPath("$.title").value("Readable " + tag))
                    .andExpect(jsonPath("$.displayTitle").value("Readable " + tag))
                    .andExpect(jsonPath("$.excerpt").value(EXCERPT))
                    .andExpect(jsonPath("$.kind").value("article"))
                    .andExpect(jsonPath("$.bodyHtml")
                            .value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("script"))))
                    .andExpect(jsonPath("$.topics[0].name").value("Risk"))
                    .andExpect(jsonPath("$.author.handle").value(org.hamcrest.Matchers.startsWith("ada")))
                    .andExpect(jsonPath("$.author.email").doesNotExist())
                    .andExpect(jsonPath("$.id").doesNotExist())
                    .andExpect(jsonPath("$.revisionNumber").value(1));
        }
    }

    @Test
    void readPostPreview_editAfterIssue_stillShowsThePinnedRevision() throws Exception {
        var id = draft("Pinned", "<p>First body</p>");
        var token = shared(id, ada());

        edit(id, "Pinned changed", "<p>Second body</p>");

        read(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Pinned " + tag))
                .andExpect(jsonPath("$.bodyHtml").value("<p>First body</p>"));
    }

    @Test
    void readPostPreview_tokenReplacedByANewerLink_is404WithTheSameBodyAndHeaders() throws Exception {
        var id = draft("Replaced", "<p>Body</p>");
        var first = shared(id, ada());
        var second = shared(id, ada());

        var replaced = read(first)
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(jsonPath("$.code").value("PREVIEW_NOT_FOUND"));
        var unknown = read(PreviewToken.generate().raw()).andExpect(status().isNotFound());
        var wellSizedMalformed = read("*".repeat(43)).andExpect(status().isNotFound());
        read(second).andExpect(status().isOk());

        assertThat(withoutInstance(replaced)).isEqualTo(withoutInstance(unknown));
        assertThat(withoutInstance(unknown)).isEqualTo(withoutInstance(wellSizedMalformed));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM content.preview_tokens WHERE post_id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    private JsonNode withoutInstance(ResultActions result) throws Exception {
        var node = (ObjectNode) json(result);
        node.remove("instance");
        node.remove("requestId");
        return node;
    }

    @Test
    void readPostPreview_expired_is404_andANewLinkDeletesExpiredRows() throws Exception {
        var id = draft("Expiring", "<p>Body</p>");
        var token = shared(id, ada());
        var later = new ReadPostPreview(
                tokenStore,
                revisions,
                postStore,
                topicStore,
                members,
                publicPosts,
                Clock.offset(clock, Duration.ofDays(7)));

        assertThatThrownBy(() -> later.readPostPreview(token))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(PreviewErrorCode.PREVIEW_NOT_FOUND));

        jdbc.update(
                "UPDATE content.preview_tokens SET created_at = created_at - interval '8 days',"
                        + " expires_at = expires_at - interval '8 days' WHERE post_id = ?",
                id);
        read(token).andExpect(status().isNotFound());
        shared(id, ada());
        assertThat(jdbc.queryForList(
                        "SELECT token_hash FROM content.preview_tokens WHERE post_id = ?", String.class, id))
                .singleElement()
                .isNotEqualTo(PreviewToken.hash(token));
    }

    @Test
    void readPostPreview_malformed_is400() throws Exception {
        read("short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(post("/api/v1/public/preview"), null, mapper.createObjectNode())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void readPostPreview_postInAnyStatus_isShown() throws Exception {
        var id = draft("Statuses", "<p>Body</p>");
        act(id, "submit", ada());
        var inReview = shared(id, ada());
        read(inReview).andExpect(status().isOk());

        act(id, "approve", admin());
        act(id, "unpublish", admin());

        read(inReview).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Statuses " + tag));
    }
}
