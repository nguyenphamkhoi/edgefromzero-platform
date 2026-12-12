package com.edgefromzero.content.sitepage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * CMS-18 against PostgreSQL (skipped without Docker): the migration seed and its constraints, the public read, the three
 * admin endpoints with their five cases, the sanitizer on save, the audit entry and two concurrent saves.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SitePagesIT extends PostgresTestBase {

    private static final String ADMIN = "/api/v1/admin/pages";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    private TestTokens tokens;
    private UUID admin;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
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

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private List<String> forbidden() {
        return List.of(
                "Bearer " + tokens.of(UUID.randomUUID(), true, true, Role.MEMBER, Role.AUTHOR),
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

    private ObjectNode body(String title, String html, Long version) {
        var body = mapper.createObjectNode().put("title", title).put("bodyHtml", html);
        if (version != null) {
            body.put("version", version);
        }
        return body;
    }

    private long versionOf(String slug) {
        return jdbc.queryForObject("SELECT version FROM content.site_pages WHERE slug = ?", Long.class, slug);
    }

    private List<JsonNode> audits(String slug, Instant since) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM content.outbox_events WHERE event_type = 'content.audit.recorded'"
                        + " AND payload->>'action' = 'page.updated' AND payload->>'targetId' = ? AND created_at >= ?"
                        + " ORDER BY created_at, id",
                String.class,
                slug,
                Timestamp.from(since));
        var nodes = new ArrayList<JsonNode>();
        for (var row : rows) {
            nodes.add(mapper.readTree(row));
        }
        return nodes;
    }

    // --- Migration

    @Test
    void migration_seedsTheThreePagesBySystem() {
        var rows = jdbc.queryForList("SELECT slug, created_by, body_html FROM content.site_pages ORDER BY slug");

        assertThat(rows).extracting(row -> row.get("slug")).containsExactly("about", "privacy", "terms");
        assertThat(rows).extracting(row -> row.get("created_by")).containsOnly("system");
    }

    @Test
    void insert_otherOrDuplicateSlug_isRefusedByTheConstraints() {
        var insert = "INSERT INTO content.site_pages (id, created_at, updated_at, created_by, updated_by, slug, title,"
                + " body_html) VALUES (?, ?, ?, 'it', 'it', ?, 'Title', '<p>x</p>')";
        var now = Timestamp.from(Instant.now());

        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "contact"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("site_pages_slug_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "about"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("site_pages_slug_uq");
    }

    // --- GET /api/v1/public/pages/{slug}

    @Test
    void readSitePage_eachFixedSlug_isPublicWithoutVersion() throws Exception {
        for (var slug : List.of("about", "privacy", "terms")) {
            send(get("/api/v1/public/pages/" + slug), null, null)
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "public, max-age=60"))
                    .andExpect(jsonPath("$.slug").value(slug))
                    .andExpect(jsonPath("$.title").isNotEmpty())
                    .andExpect(jsonPath("$.bodyHtml").isNotEmpty())
                    .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                    .andExpect(jsonPath("$.version").doesNotExist());
        }
    }

    @Test
    void readSitePage_otherSlug_isNotFound() throws Exception {
        send(get("/api/v1/public/pages/contact"), null, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- GET /api/v1/admin/pages

    @Test
    void listSitePages_administrator_returnsTheThreeInFooterOrder() throws Exception {
        send(get(ADMIN), admin(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].slug").value("about"))
                .andExpect(jsonPath("$[1].slug").value("privacy"))
                .andExpect(jsonPath("$[2].slug").value("terms"))
                .andExpect(jsonPath("$[0].updatedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].bodyHtml").doesNotExist());
    }

    @Test
    void listSitePages_withoutSiteSettings_isForbidden() throws Exception {
        for (var token : forbidden()) {
            send(get(ADMIN), token, null).andExpect(status().isForbidden());
        }
        send(get(ADMIN), null, null).andExpect(status().isUnauthorized());
    }

    // --- GET /api/v1/admin/pages/{slug}

    @Test
    void findSitePageForEdit_administrator_returnsBodyAndVersion() throws Exception {
        send(get(ADMIN + "/terms"), admin(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("terms"))
                .andExpect(jsonPath("$.bodyHtml").isNotEmpty())
                .andExpect(jsonPath("$.version").value(versionOf("terms")));
    }

    @Test
    void findSitePageForEdit_otherSlugOrForbidden_isNotFoundOrForbidden() throws Exception {
        send(get(ADMIN + "/contact"), admin(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        for (var token : forbidden()) {
            send(get(ADMIN + "/about"), token, null).andExpect(status().isForbidden());
        }
    }

    // --- PUT /api/v1/admin/pages/{slug}

    @Test
    void saveSitePage_scriptInBody_isStrippedLiveAtOnceAndAudited() throws Exception {
        var since = Instant.now().minusSeconds(1);
        var version = versionOf("privacy");
        var html = "<p>We keep <strong>little</strong>.</p><script>alert(1)</script>"
                + "<p><img src=\"/media/content/2026/12/a.png\" alt=\"a\"></p>";

        var answer = send(put(ADMIN + "/privacy"), admin(), body("  Privacy policy  ", html, version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Privacy policy"))
                .andExpect(jsonPath("$.version").value(version + 1))
                .andReturn()
                .getResponse()
                .getContentAsString();

        var saved = mapper.readTree(answer).get("bodyHtml").asText();
        assertThat(saved).contains("<strong>little</strong>").contains("/media/content/2026/12/a.png");
        assertThat(saved).doesNotContain("script").doesNotContain("alert");
        assertThat(versionOf("privacy")).isEqualTo(version + 1);
        send(get("/api/v1/public/pages/privacy"), null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bodyHtml").value(saved));

        var audits = audits("privacy", since);
        assertThat(audits).hasSize(1);
        var entry = audits.getFirst();
        assertThat(entry.get("actorId").asText()).isEqualTo(admin.toString());
        assertThat(entry.get("actorLabel").asText()).startsWith("adm");
        assertThat(entry.get("targetType").asText()).isEqualTo("page");
        assertThat(entry.get("after").get("title").asText()).isEqualTo("Privacy policy");
        assertThat(entry.get("after").get("bodyLength").asInt()).isEqualTo(saved.length());
        assertThat(entry.toString()).doesNotContain("little");
    }

    @Test
    void saveSitePage_invalidFields_isValidationFailed() throws Exception {
        var version = versionOf("about");
        for (var bad : List.of(
                body("   ", "<p>x</p>", version),
                body("a".repeat(101), "<p>x</p>", version),
                body("About", "<p>x</p>", null),
                body("About", "a".repeat(300_001), version))) {
            send(put(ADMIN + "/about"), admin(), bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(versionOf("about")).isEqualTo(version);
    }

    @Test
    void saveSitePage_withoutSiteSettings_isForbidden() throws Exception {
        var version = versionOf("about");
        for (var token : forbidden()) {
            send(put(ADMIN + "/about"), token, body("Hacked", "<p>x</p>", version))
                    .andExpect(status().isForbidden());
        }
        assertThat(versionOf("about")).isEqualTo(version);
    }

    @Test
    void saveSitePage_otherSlug_isNotFound() throws Exception {
        send(put(ADMIN + "/contact"), admin(), body("Contact", "<p>x</p>", 0L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void saveSitePage_staleVersion_isPageVersionConflict() throws Exception {
        var version = versionOf("terms");
        send(put(ADMIN + "/terms"), admin(), body("Terms", "<p>First</p>", version))
                .andExpect(status().isOk());

        send(put(ADMIN + "/terms"), admin(), body("Terms", "<p>Second</p>", version))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAGE_VERSION_CONFLICT"));
        assertThat(versionOf("terms")).isEqualTo(version + 1);
    }

    @Test
    void saveSitePage_twoConcurrentSavesWithOneVersion_oneWinsOneConflicts() throws Exception {
        var since = Instant.now().minusSeconds(1);
        var version = versionOf("about");
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < 2; i++) {
                var text = "<p>Writer " + i + "</p>";
                calls.add(() -> {
                    start.await();
                    return send(put(ADMIN + "/about"), admin(), body("About", text, version))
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
        assertThat(versionOf("about")).isEqualTo(version + 1);
        assertThat(audits("about", since)).hasSize(1);
    }
}
