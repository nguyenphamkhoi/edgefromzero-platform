package com.edgefromzero.admin.sitesettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.facade.SiteSettingKeys;
import com.edgefromzero.admin.facade.SiteSettings;
import com.edgefromzero.admin.facade.SocialLink;
import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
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
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * ADM-05 against PostgreSQL (skipped without Docker): the three endpoints with their cases, the cache seen through the
 * facade, the audit entries in the admin outbox, a stored value that no longer validates, and two parallel saves.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SiteSettingsIT extends PostgresTestBase {

    private static final String ADMIN = "/api/v1/admin/settings";
    private static final String PUBLIC = "/api/v1/public/site";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private SiteSettings settings;

    @Autowired
    private CachedSiteSettings cache;

    private TestTokens tokens;
    private UUID admin;

    @BeforeEach
    void setUp() {
        reset();
        tokens = new TestTokens(issuer);
        admin = account("adm", Role.MEMBER, Role.ADMIN);
    }

    @AfterEach
    void reset() {
        jdbc.update("DELETE FROM admin.site_settings");
        cache.evict();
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

    private ResultActions read(String token) throws Exception {
        var request = get(ADMIN);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private ResultActions save(String token, String json) throws Exception {
        var request = put(ADMIN).contentType(MediaType.APPLICATION_JSON).content(json);
        if (token != null) {
            request.header("Authorization", token);
        }
        return mvc.perform(request);
    }

    private ResultActions save(ObjectNode values) throws Exception {
        return save(admin(), mapper.writeValueAsString(mapper.createObjectNode().set("values", values)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static JsonNode setting(JsonNode body, String key) {
        for (var item : body.get("settings")) {
            if (item.get("key").asText().equals(key)) {
                return item;
            }
        }
        throw new AssertionError("No setting " + key);
    }

    private int rows() {
        return jdbc.queryForObject("SELECT count(*) FROM admin.site_settings", Integer.class);
    }

    private List<JsonNode> audits() throws Exception {
        var payloads = new ArrayList<JsonNode>();
        for (var row : jdbc.queryForList(
                "SELECT payload::text FROM admin.outbox_events WHERE event_type = 'admin.audit.recorded'"
                        + " AND payload ->> 'actorId' = ? ORDER BY created_at, id",
                String.class,
                admin.toString())) {
            payloads.add(mapper.readTree(row));
        }
        return payloads;
    }

    // --- GET /api/v1/admin/settings

    @Test
    void readSettings_emptyTable_listsEveryKeyAtItsDefault() throws Exception {
        var result = read(admin()).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));

        var body = body(result);
        assertThat(body.get("settings")).hasSize(SiteSettingKeys.ALL.size());
        var name = setting(body, "site.name");
        assertThat(name.get("group").asText()).isEqualTo("SITE");
        assertThat(name.get("value").asText()).isEqualTo("EdgeFromZero");
        assertThat(name.get("defaultValue").asText()).isEqualTo("EdgeFromZero");
        assertThat(name.get("updatedAt").isNull()).isTrue();
        assertThat(setting(body, "forum.limits.level3.repliesPerDay")
                        .get("value")
                        .asText())
                .isEmpty();
        assertThat(setting(body, "trust.level1.readMinutes").get("value").asInt())
                .isEqualTo(30);
        assertThat(setting(body, "site.socialLinks").get("value").isArray()).isTrue();
        assertThat(setting(body, "registration.open").get("group").asText()).isEqualTo("REGISTRATION");
    }

    @Test
    void readSettings_moderatorMemberAdminWithoutMfaOrGuest_isRefused() throws Exception {
        var moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        var member = account("mem", Role.MEMBER);

        read("Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        read("Bearer " + tokens.of(member, true, false, Role.MEMBER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        read("Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        read(null).andExpect(status().isUnauthorized());
    }

    // --- PUT /api/v1/admin/settings

    @Test
    void updateSettings_siteGroup_isStoredAnsweredAndSeenByTheFacadeAndThePublicSite() throws Exception {
        var values = mapper.createObjectNode()
                .put("site.name", "  Edge Lab ")
                .put("site.tagline", "Build your edge")
                .put("site.description", "Trading systems from zero")
                .put("site.banner", "Maintenance tonight")
                .put("site.betaBadge", false);
        values.putArray("site.socialLinks").addObject().put("name", "YouTube").put("url", "https://youtube.com/@e");
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("EdgeFromZero"); // cached before the save

        var body = body(save(values).andExpect(status().isOk()));

        assertThat(setting(body, "site.name").get("value").asText()).isEqualTo("Edge Lab");
        assertThat(setting(body, "site.name").get("updatedAt").isNull()).isFalse();
        assertThat(rows()).isEqualTo(6);
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("Edge Lab");
        assertThat(settings.get(SiteSettingKeys.SITE_SOCIAL_LINKS))
                .containsExactly(new SocialLink("YouTube", "https://youtube.com/@e"));
        mvc.perform(get(PUBLIC))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60"))
                .andExpect(jsonPath("$.name").value("Edge Lab"))
                .andExpect(jsonPath("$.tagline").value("Build your edge"))
                .andExpect(jsonPath("$.description").value("Trading systems from zero"))
                .andExpect(jsonPath("$.socialLinks[0].url").value("https://youtube.com/@e"))
                .andExpect(jsonPath("$.banner").value("Maintenance tonight"))
                .andExpect(jsonPath("$.betaBadge").value(false))
                .andExpect(jsonPath("$.beta").value(true))
                .andExpect(jsonPath("$.registrationOpen").value(true));
    }

    @Test
    void updateSettings_registrationTrustLimitsAndQuotas_areStoredAndRead() throws Exception {
        save(mapper.createObjectNode().put("registration.open", false)).andExpect(status().isOk());
        save(mapper.createObjectNode()
                        .put("trust.level1.readMinutes", 45)
                        .put("trust.level2.replies", 25)
                        .put("trust.level2.maxUpheldReports", 1))
                .andExpect(status().isOk());
        save(mapper.createObjectNode()
                        .put("forum.limits.level2.linksPerPost", 8)
                        .put("forum.limits.level3.linksPerPost", 8)
                        .put("forum.limits.youtubeMinLevel", 3))
                .andExpect(status().isOk());
        save(mapper.createObjectNode().put("quota.journalImageMb", 1000)).andExpect(status().isOk());

        assertThat(settings.get(SiteSettingKeys.REGISTRATION_OPEN)).isFalse();
        assertThat(settings.get(SiteSettingKeys.TRUST_LEVEL1_READ_MINUTES)).isEqualTo(45);
        assertThat(settings.get(SiteSettingKeys.TRUST_LEVEL2_REPLIES)).isEqualTo(25);
        assertThat(settings.get(SiteSettingKeys.TRUST_LEVEL2_MAX_UPHELD_REPORTS))
                .isEqualTo(1);
        assertThat(settings.get(SiteSettingKeys.linksPerPost(2))).isEqualTo(OptionalInt.of(8));
        assertThat(settings.get(SiteSettingKeys.linksPerPost(3))).isEqualTo(OptionalInt.of(8));
        assertThat(settings.get(SiteSettingKeys.FORUM_YOUTUBE_MIN_LEVEL)).isEqualTo(3);
        assertThat(settings.get(SiteSettingKeys.QUOTA_JOURNAL_IMAGE_MB)).isEqualTo(1000);
        assertThat(rows()).isEqualTo(8);
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.registrationOpen").value(false));
    }

    @Test
    void updateSettings_nullResetsToTheDefaultAndDeletesTheRow() throws Exception {
        save(mapper.createObjectNode().put("quota.forumImageMb", 80).put("site.banner", "Hi"))
                .andExpect(status().isOk());

        var body = body(save(admin(), "{\"values\":{\"quota.forumImageMb\":null,\"site.banner\":\"\"}}")
                .andExpect(status().isOk()));

        assertThat(setting(body, "quota.forumImageMb").get("value").asInt()).isEqualTo(50);
        assertThat(setting(body, "quota.forumImageMb").get("updatedAt").isNull())
                .isTrue();
        assertThat(rows()).isZero();
        assertThat(settings.get(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB)).isEqualTo(50);
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.banner").isEmpty());
    }

    @Test
    void updateSettings_auditsEachChangedKeyWithBeforeAndAfter() throws Exception {
        save(mapper.createObjectNode()
                        .put("registration.open", false)
                        .put("trust.level1.replies", 7)
                        .put("site.name", "EdgeFromZero"))
                .andExpect(status().isOk());

        var audits = audits();
        assertThat(audits).hasSize(2);
        var byKey = new java.util.HashMap<String, JsonNode>();
        audits.forEach(a -> byKey.put(a.get("targetId").asText(), a));
        var open = byKey.get("registration.open");
        assertThat(open.get("action").asText()).isEqualTo("setting.changed");
        assertThat(open.get("targetType").asText()).isEqualTo("setting");
        assertThat(open.get("actorLabel").asText()).startsWith("adm");
        assertThat(open.get("before").get("value").asBoolean()).isTrue();
        assertThat(open.get("after").get("value").asBoolean()).isFalse();
        var replies = byKey.get("trust.level1.replies");
        assertThat(replies.get("before").get("value").asInt()).isEqualTo(5);
        assertThat(replies.get("after").get("value").asInt()).isEqualTo(7);
    }

    @Test
    void updateSettings_invalidValues_areSettingInvalidNamingTheKeyAndWriteNothing() throws Exception {
        var cases = List.of(
                mapper.createObjectNode().put("site.name", "Edge").put("site.colour", "red"),
                mapper.createObjectNode().put("site.name", "Edge").put("registration.open", "no"),
                mapper.createObjectNode().put("site.name", "Edge").put("quota.contentImageMb", 10_001),
                mapper.createObjectNode().put("site.name", "Edge").put("trust.level2.accountDays", 1),
                mapper.createObjectNode().put("site.name", "Edge").put("forum.limits.level1.threadsPerDay", ""));
        var keys = List.of(
                "site.colour",
                "registration.open",
                "quota.contentImageMb",
                "trust.level2.accountDays",
                "forum.limits.level1.threadsPerDay");

        for (var i = 0; i < cases.size(); i++) {
            save(cases.get(i))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("SETTING_INVALID"))
                    .andExpect(jsonPath("$.errors[0].field").value(keys.get(i)))
                    .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
        }
        assertThat(rows()).isZero();
        assertThat(audits()).isEmpty();
        assertThat(settings.get(SiteSettingKeys.SITE_NAME)).isEqualTo("EdgeFromZero");
    }

    @Test
    void updateSettings_noKeysTooManyOrNoBody_isValidationFailed() throws Exception {
        save(admin(), "{\"values\":{}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        var many = mapper.createObjectNode();
        for (var i = 0; i < 61; i++) {
            many.put("site.k" + i, 1);
        }
        save(many)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        save(admin(), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        save(admin(), "nope")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void updateSettings_withoutSiteSettingsPermission_isRefusedAndWritesNothing() throws Exception {
        var moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        var json = "{\"values\":{\"registration.open\":false}}";

        save("Bearer " + tokens.of(moderator, true, true, Role.MEMBER, Role.MODERATOR), json)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        save("Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN), json)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        save(null, json).andExpect(status().isUnauthorized());
        assertThat(rows()).isZero();
    }

    @Test
    void storedValueThatNoLongerValidates_readsAsTheDefault() throws Exception {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO admin.site_settings (id, created_at, updated_at, created_by, updated_by, version, key,"
                        + " value) VALUES (?, ?, ?, 'it', 'it', 0, 'quota.forumImageMb', '\"lots\"'::jsonb)",
                UUID.randomUUID(),
                now,
                now);
        cache.evict();

        assertThat(settings.get(SiteSettingKeys.QUOTA_FORUM_IMAGE_MB)).isEqualTo(50);
        var body = body(read(admin()).andExpect(status().isOk()));
        assertThat(setting(body, "quota.forumImageMb").get("value").asInt()).isEqualTo(50);
    }

    @Test
    void updateSettings_twoParallelSavesThatBreakARuleTogether_oneIsRefused() throws Exception {
        // Each save alone keeps level 2's replies at or above level 1's; both together would not.
        var raiseLevel1 = mapper.writeValueAsString(mapper.createObjectNode()
                .set("values", mapper.createObjectNode().put("trust.level1.replies", 15)));
        var lowerLevel2 = mapper.writeValueAsString(mapper.createObjectNode()
                .set("values", mapper.createObjectNode().put("trust.level2.replies", 10)));
        var token = admin();
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> saves = List.of(
                    () -> {
                        start.await();
                        return save(token, raiseLevel1)
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    },
                    () -> {
                        start.await();
                        return save(token, lowerLevel2)
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    });
            var futures = saves.stream().map(pool::submit).toList();
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var future : futures) {
                statuses.add(future.get());
            }

            assertThat(statuses).containsExactlyInAnyOrder(200, 400);
        } finally {
            pool.shutdownNow();
        }
        assertThat(settings.get(SiteSettingKeys.TRUST_LEVEL2_REPLIES))
                .isGreaterThanOrEqualTo(settings.get(SiteSettingKeys.TRUST_LEVEL1_REPLIES));
    }

    // --- GET /api/v1/public/site

    @Test
    void readPublicSite_guest_seesOnlyTheListedFieldsWithTheDefaults() throws Exception {
        var body = body(mvc.perform(get(PUBLIC))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60")));

        var fields = new ArrayList<String>();
        body.fieldNames().forEachRemaining(fields::add);
        assertThat(fields)
                .containsExactlyInAnyOrder(
                        "name",
                        "tagline",
                        "description",
                        "socialLinks",
                        "banner",
                        "registrationOpen",
                        "betaBadge",
                        "beta");
        assertThat(body.get("name").asText()).isEqualTo("EdgeFromZero");
        assertThat(body.get("banner").isNull()).isTrue();
        assertThat(body.get("registrationOpen").asBoolean()).isTrue();
        assertThat(body.get("betaBadge").asBoolean()).isTrue();
        assertThat(body.get("beta").asBoolean()).isTrue(); // SITE_BETA is unset in tests
    }
}
