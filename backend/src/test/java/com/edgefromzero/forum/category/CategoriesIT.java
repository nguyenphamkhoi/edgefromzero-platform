package com.edgefromzero.forum.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.forum.category.application.CategorySlugTakenException;
import com.edgefromzero.forum.category.application.CategoryStore;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.category.domain.SystemKey;
import com.edgefromzero.forum.category.domain.WhoCanStart;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * FRM-01 against PostgreSQL (skipped without Docker): the seeded System category, the five endpoints with their cases,
 * MFA, the Slug constraint under concurrency, the audit entries in the forum outbox and {@code systemCategory}.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class CategoriesIT extends PostgresTestBase {

    private static final String PUBLIC = "/api/v1/public/forum/categories";
    private static final String ADMIN = "/api/v1/admin/forum/categories";
    private static final UUID BLOG_DISCUSSIONS_ID = UUID.fromString("0193b5a0-0000-7000-8000-000000000001");
    private static final UUID TRADE_REVIEWS_ID = UUID.fromString("0193b5a0-0000-7000-8000-000000000002");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private CategoryStore store;

    @Autowired
    private TransactionTemplate transactions;

    private TestTokens tokens;
    private UUID admin;
    private UUID member;
    private String tag;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().substring(0, 8);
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

    private String admin() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private String member() {
        return "Bearer " + tokens.of(member, true, false, Role.MEMBER);
    }

    private String handleOf(UUID id) {
        return jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, id);
    }

    private ObjectNode body(String slug, String name, int position) {
        return mapper.createObjectNode()
                .put("name", name)
                .put("slug", slug)
                .put("description", "About " + name)
                .put("position", position)
                .put("colour", "#AABBCC")
                .put("whoCanStart", "EVERYONE")
                .put("qaMode", false);
    }

    private ObjectNode edit(JsonNode category) {
        var edit = mapper.createObjectNode()
                .put("name", category.get("name").asText())
                .put("position", category.get("position").asInt())
                .put("colour", category.get("colour").asText())
                .put("whoCanStart", category.get("whoCanStart").asText())
                .put("qaMode", category.get("qaMode").asBoolean())
                .put("version", category.get("version").asLong());
        if (category.hasNonNull("description")) {
            edit.put("description", category.get("description").asText());
        }
        return edit;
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

    private JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private JsonNode create(String slug, String name, int position) throws Exception {
        return read(send(post(ADMIN), admin(), body(slug, name, position)).andExpect(status().isCreated()));
    }

    private JsonNode adminRow(String slug) throws Exception {
        var all = read(send(get(ADMIN), admin(), null).andExpect(status().isOk()));
        for (var category : all) {
            if (category.get("slug").asText().equals(slug)) {
                return category;
            }
        }
        throw new AssertionError("No category " + slug);
    }

    private List<JsonNode> auditPayloads(String id) throws Exception {
        var rows = jdbc.queryForList(
                "SELECT payload::text FROM forum.outbox_events WHERE event_type = 'forum.audit.recorded'"
                        + " AND payload ->> 'targetId' = ? ORDER BY created_at, id",
                String.class,
                id);
        var payloads = new ArrayList<JsonNode>();
        for (var row : rows) {
            payloads.add(mapper.readTree(row));
        }
        return payloads;
    }

    // --- the seeded System category and systemCategory

    @Test
    void migration_seedsBlogDiscussions_andSystemCategoryFindsIt() {
        var category = store.systemCategory(SystemKey.BLOG_DISCUSSIONS);

        assertThat(category.id()).isEqualTo(BLOG_DISCUSSIONS_ID);
        assertThat(category.slug()).isEqualTo("blog-discussions");
        assertThat(category.system()).isTrue();
        assertThat(category.details().whoCanStart()).isEqualTo(WhoCanStart.STAFF);
        assertThat(category.details().qaMode()).isFalse();
    }

    @Test
    void migration_seedsTradeReviews_andSystemCategoryFindsIt() {
        var category = store.systemCategory(SystemKey.TRADE_REVIEWS);

        assertThat(category.id()).isEqualTo(TRADE_REVIEWS_ID);
        assertThat(category.slug()).isEqualTo("trade-reviews");
        assertThat(category.details().name()).isEqualTo("Trade reviews");
        assertThat(category.system()).isTrue();
        assertThat(category.details().whoCanStart()).isEqualTo(WhoCanStart.STAFF);
        assertThat(category.details().qaMode()).isFalse();
    }

    @Test
    void systemCategory_missing_failsFast() {
        transactions.executeWithoutResult(status -> {
            jdbc.update("UPDATE forum.categories SET system_key = NULL WHERE system_key = 'TRADE_REVIEWS'");
            assertThatThrownBy(() -> store.systemCategory(SystemKey.TRADE_REVIEWS))
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("TRADE_REVIEWS");
            status.setRollbackOnly();
        });
    }

    @Test
    void constraints_refuseRowsTheCodeWouldRefuse() {
        var now = Timestamp.from(Instant.now());
        var insert = "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, slug, name,"
                + " colour, system_key) VALUES (?, ?, ?, 'it', 'it', ?, 'Name', ?, ?)";

        assertThatThrownBy(() ->
                        jdbc.update(insert, UUID.randomUUID(), now, now, "b-" + tag, "#aabbcc", "BLOG_DISCUSSIONS"))
                .hasMessageContaining("categories_system_key_uq");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "c-" + tag, "#AABBCC", null))
                .hasMessageContaining("categories_colour_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "Bad Slug", "#aabbcc", null))
                .hasMessageContaining("categories_slug_chk");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), now, now, "d-" + tag, "#aabbcc", "OTHER"))
                .hasMessageContaining("categories_system_key_chk");
    }

    @Test
    void insert_slugAlreadyStored_isSlugTakenThroughTheConstraint() {
        var details = CategoryDetails.of("Race", null, 0, "#000000", "EVERYONE", false);
        var slug = "race-" + tag;
        store.insert(Category.create(UUID.randomUUID(), slug, details, Instant.now()), "it");

        assertThatThrownBy(() -> store.insert(Category.create(UUID.randomUUID(), slug, details, Instant.now()), "it"))
                .isInstanceOf(CategorySlugTakenException.class);
    }

    // --- GET /api/v1/public/forum/categories

    @Test
    void listPublicCategories_guest_seesEveryCategoryByPositionWithoutStaffFields() throws Exception {
        create("zz-" + tag, "Zulu " + tag, 9000);
        create("aa-" + tag, "Alpha " + tag, 9000);
        create("first-" + tag, "First " + tag, 8999);

        var listed = read(send(get(PUBLIC), null, null).andExpect(status().isOk()));

        var slugs = new ArrayList<String>();
        listed.forEach(category -> slugs.add(category.get("slug").asText()));
        assertThat(slugs).containsSubsequence("first-" + tag, "aa-" + tag, "zz-" + tag);
        var blog = listed.get(slugs.indexOf("blog-discussions"));
        assertThat(blog.get("system").asBoolean()).isTrue();
        assertThat(blog.get("whoCanStart").asText()).isEqualTo("STAFF");
        // The system category is shared by every test class (CMS-08 opens Discussion threads in it), so its thread
        // count and latest thread are not asserted here.
        assertThat(blog.has("threadCount")).isTrue();
        assertThat(blog.has("position")).isFalse();
        assertThat(blog.has("version")).isFalse();
    }

    // --- GET /api/v1/admin/forum/categories

    @Test
    void listAdminCategories_administrator_seesPositionAndVersion() throws Exception {
        create("adm-" + tag, "Admin list " + tag, 42);

        var row = adminRow("adm-" + tag);

        assertThat(row.get("position").asInt()).isEqualTo(42);
        assertThat(row.get("version").asLong()).isZero();
        assertThat(row.get("system").asBoolean()).isFalse();
    }

    @Test
    void staffEndpoints_memberGuestOrNoSecondFactor_areRefused() throws Exception {
        send(get(ADMIN), member(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(get(ADMIN), "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        send(get(ADMIN), null, null).andExpect(status().isUnauthorized());
    }

    // --- POST /api/v1/admin/forum/categories

    @Test
    void createCategory_administrator_isStoredAndAudited() throws Exception {
        var created = create("strategy-" + tag, "  Strategy " + tag + " ", 7);

        assertThat(created.get("name").asText()).isEqualTo("Strategy " + tag);
        assertThat(created.get("colour").asText()).isEqualTo("#aabbcc");
        assertThat(created.get("version").asLong()).isZero();
        var id = created.get("id").asText();
        var row = jdbc.queryForMap(
                "SELECT slug, created_by, system_key FROM forum.categories WHERE id = ?", UUID.fromString(id));
        assertThat(row.get("slug")).isEqualTo("strategy-" + tag);
        assertThat(row.get("created_by")).isEqualTo(admin.toString());
        assertThat(row.get("system_key")).isNull();
        var audit = auditPayloads(id);
        assertThat(audit).hasSize(1);
        assertThat(audit.get(0).get("action").asText()).isEqualTo("category.created");
        assertThat(audit.get(0).get("actorLabel").asText()).isEqualTo(handleOf(admin));
        assertThat(audit.get(0).get("after").get("slug").asText()).isEqualTo("strategy-" + tag);
        assertThat(audit.get(0).get("before").isNull()).isTrue();
    }

    @Test
    void createCategory_brokenRules_areValidationFailed() throws Exception {
        var slug = "v-" + tag;
        var withoutQaMode = body(slug, "Name", 0);
        withoutQaMode.remove("qaMode");
        var bodies = List.of(
                withoutQaMode,
                body("V", "Name", 0),
                body("-" + slug, "Name", 0),
                body("x".repeat(41), "Name", 0),
                body(slug, "N", 0),
                body(slug, "n".repeat(51), 0),
                body(slug, "Name", 10_000),
                body(slug, "Name", -1),
                body(slug, "Name", 0).put("colour", "red"),
                body(slug, "Name", 0).put("description", "d".repeat(301)),
                body(slug, "Name", 0).put("whoCanStart", "ANYONE"),
                body(slug, "Name", 0).putNull("qaMode"));
        for (var body : bodies) {
            send(post(ADMIN), admin(), body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.categories WHERE slug = ?", Integer.class, slug))
                .isZero();
    }

    @Test
    void createCategory_member_isForbidden() throws Exception {
        send(post(ADMIN), member(), body("m-" + tag, "Member", 0))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void createCategory_takenSlug_isSlugTaken() throws Exception {
        send(post(ADMIN), admin(), body("blog-discussions", "Another", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_SLUG_TAKEN"));
    }

    @Test
    void createCategory_sameSlugConcurrently_oneWinsTheOthersAreSlugTaken() throws Exception {
        var slug = "race-api-" + tag;
        var threads = 6;
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (int i = 0; i < threads; i++) {
                var name = "Race " + i;
                calls.add(() -> {
                    start.await();
                    return send(post(ADMIN), admin(), body(slug, name, 0))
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
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM forum.categories WHERE slug = ?", Integer.class, slug))
                .isEqualTo(1);
    }

    // --- PUT /api/v1/admin/forum/categories/{id}

    @Test
    void updateCategory_administrator_changesFieldsKeepsTheSlugAndAuditsTheChanges() throws Exception {
        var created = create("upd-" + tag, "Before " + tag, 1);
        var id = created.get("id").asText();
        var edit = edit(created).put("name", "After " + tag).put("qaMode", true).put("slug", "ignored-" + tag);

        var updated = read(send(put(ADMIN + "/" + id), admin(), edit).andExpect(status().isOk()));

        assertThat(updated.get("name").asText()).isEqualTo("After " + tag);
        assertThat(updated.get("qaMode").asBoolean()).isTrue();
        assertThat(updated.get("slug").asText()).isEqualTo("upd-" + tag);
        assertThat(updated.get("version").asLong()).isEqualTo(1);
        var audit = auditPayloads(id);
        assertThat(audit).hasSize(2);
        var entry = audit.get(1);
        assertThat(entry.get("action").asText()).isEqualTo("category.updated");
        assertThat(entry.get("before").get("name").asText()).isEqualTo("Before " + tag);
        assertThat(entry.get("before").get("qaMode").asBoolean()).isFalse();
        assertThat(entry.get("after").get("qaMode").asBoolean()).isTrue();
        assertThat(entry.get("after").has("colour")).isFalse();
    }

    @Test
    void updateCategory_staleVersion_isConflict_andBrokenRuleIsValidationFailed() throws Exception {
        var created = create("stale-" + tag, "Stale " + tag, 1);
        var path = ADMIN + "/" + created.get("id").asText();
        send(put(path), admin(), edit(created).put("name", "First edit")).andExpect(status().isOk());

        send(put(path), admin(), edit(created).put("name", "Second edit"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        send(put(path), admin(), edit(created).put("colour", "#12345"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        send(put(path), admin(), edit(created).putNull("version"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void updateCategory_memberIsForbidden_unknownIsNotFound() throws Exception {
        var created = create("forb-" + tag, "Forbidden " + tag, 1);

        send(put(ADMIN + "/" + created.get("id").asText()), member(), edit(created))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        send(put(ADMIN + "/" + UUID.randomUUID()), admin(), edit(created))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void updateCategory_systemCategory_renamesButKeepsWhoCanStartAndQaMode() throws Exception {
        var original = adminRow("blog-discussions");
        var path = ADMIN + "/" + BLOG_DISCUSSIONS_ID;
        try {
            send(put(path), admin(), edit(original).put("whoCanStart", "EVERYONE"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CATEGORY_SYSTEM_PROTECTED"));
            send(put(path), admin(), edit(original).put("qaMode", true))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("CATEGORY_SYSTEM_PROTECTED"));

            var renamed = read(send(put(path), admin(), edit(original).put("name", "Post talk " + tag))
                    .andExpect(status().isOk()));

            assertThat(renamed.get("name").asText()).isEqualTo("Post talk " + tag);
            assertThat(renamed.get("slug").asText()).isEqualTo("blog-discussions");
            assertThat(renamed.get("system").asBoolean()).isTrue();
        } finally {
            var current = adminRow("blog-discussions");
            send(
                            put(path),
                            admin(),
                            edit(current).put("name", original.get("name").asText()))
                    .andExpect(status().isOk());
        }
    }

    // --- DELETE /api/v1/admin/forum/categories/{id}

    @Test
    void deleteCategory_administrator_deletesAndAudits() throws Exception {
        var created = create("del-" + tag, "Delete " + tag, 1);
        var id = created.get("id").asText();

        send(delete(ADMIN + "/" + id), admin(), null).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM forum.categories WHERE id = ?", Integer.class, UUID.fromString(id)))
                .isZero();
        var audit = auditPayloads(id);
        assertThat(audit).hasSize(2);
        assertThat(audit.get(1).get("action").asText()).isEqualTo("category.deleted");
        assertThat(audit.get(1).get("before").get("slug").asText()).isEqualTo("del-" + tag);
        assertThat(audit.get(1).get("after").isNull()).isTrue();
        send(delete(ADMIN + "/" + id), admin(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void deleteCategory_systemCategoryIsProtected_memberIsForbidden() throws Exception {
        send(delete(ADMIN + "/" + BLOG_DISCUSSIONS_ID), admin(), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_SYSTEM_PROTECTED"));
        send(delete(ADMIN + "/" + BLOG_DISCUSSIONS_ID), member(), null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertThat(store.systemCategory(SystemKey.BLOG_DISCUSSIONS).id()).isEqualTo(BLOG_DISCUSSIONS_ID);
    }
}
