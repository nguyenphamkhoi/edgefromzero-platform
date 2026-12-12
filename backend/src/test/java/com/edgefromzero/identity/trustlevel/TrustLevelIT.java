package com.edgefromzero.identity.trustlevel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.forum.facade.ForumActivity;
import com.edgefromzero.forum.facade.ForumActivity.MemberActivity;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.identity.trustlevel.application.TrustLevelJob;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * IDN-15 against PostgreSQL (skipped without Docker): the nightly job with the forum facade replaced by a stub holding
 * exact numbers on both sides of every threshold, the Administrator's override, and the level on the public profile and
 * the staff user page. The job walks every account of the shared database; the assertions read only this class's rows.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
@Import(TrustLevelIT.Stubs.class)
class TrustLevelIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/users/";
    /** The margin on each side of an account-age threshold. */
    private static final Duration HOUR = Duration.ofHours(1);

    /** The forum facade as a stub: the numbers a test sets, zeros for everyone else; records the ids of each call. */
    static class StubActivity implements ForumActivity {
        final Map<UUID, MemberActivity> values = new ConcurrentHashMap<>();
        final List<Set<UUID>> calls = new CopyOnWriteArrayList<>();

        @Override
        public Map<UUID, MemberActivity> activityOf(Set<UUID> memberIds) {
            calls.add(Set.copyOf(memberIds));
            var result = new HashMap<UUID, MemberActivity>();
            memberIds.forEach(id -> result.put(id, values.getOrDefault(id, MemberActivity.NONE)));
            return result;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Stubs {
        @Bean
        @Primary
        StubActivity trustLevelForumActivity() {
            return new StubActivity();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Clock clock;

    @Autowired
    private TrustLevelJob job;

    @Autowired
    private StubActivity activity;

    @Autowired
    private CachedSiteSettings siteSettingsCache;

    private TestTokens tokens;
    private String tag;
    private int counter;
    private UUID admin;

    @BeforeEach
    void setUp() {
        tokens = new TestTokens(issuer);
        tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        activity.values.clear();
        activity.calls.clear();
        admin = account("ACTIVE", Duration.ofDays(400), 0, false);
        jdbc.update(
                "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'ADMIN', ?), (?, 'MEMBER', ?)",
                admin,
                Timestamp.from(clock.instant()),
                admin,
                Timestamp.from(clock.instant()));
    }

    @AfterEach
    void tearDown() {
        new SiteSettingRows(jdbc, siteSettingsCache).clear();
    }

    // --- fixtures

    private UUID account(String status, Duration age, int level, boolean locked) {
        var id = UUID.randomUUID();
        var now = clock.instant();
        var handle = "tl" + tag + (counter++);
        var deleted = status.equals("DELETED");
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level, trust_level_locked)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Trust Tester', ?, ?, ?, ?)",
                id,
                Timestamp.from(now.minus(age)),
                Timestamp.from(now),
                deleted ? null : handle + "@example.com",
                deleted ? null : handle,
                status,
                status.equals("PENDING_VERIFICATION") || deleted ? null : Timestamp.from(now),
                level,
                locked);
        return id;
    }

    private UUID member(Duration age, int readMinutes, long replies, long upheld) {
        var id = account("ACTIVE", age, 0, false);
        activity.values.put(id, new MemberActivity(0, replies, 0, 0, upheld, 1, readMinutes, null));
        return id;
    }

    private static Duration days(long days) {
        return Duration.ofDays(days);
    }

    private int level(UUID id) {
        return jdbc.queryForObject("SELECT trust_level FROM identity.users WHERE id = ?", Integer.class, id);
    }

    private boolean locked(UUID id) {
        return jdbc.queryForObject("SELECT trust_level_locked FROM identity.users WHERE id = ?", Boolean.class, id);
    }

    private int events(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                        + " AND payload->>'userId' = ? AND payload->'changed' = '[\"trustLevel\"]'::jsonb",
                Integer.class,
                id.toString());
    }

    private List<Map<String, Object>> audits(UUID id) {
        return jdbc.queryForList(
                "SELECT payload->>'actorId' AS actor_id, payload->>'actorLabel' AS actor_label,"
                        + " payload->'before'->>'level' AS before_level, payload->'after'->>'level' AS after_level,"
                        + " payload->'after'->>'locked' AS after_locked FROM identity.outbox_events"
                        + " WHERE event_type = 'identity.audit.recorded' AND payload->>'targetId' = ?"
                        + " AND payload->>'action' = 'user.trust-level-changed' ORDER BY created_at",
                id.toString());
    }

    private String adminToken() {
        return "Bearer " + tokens.of(admin, true, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions override(UUID target, String body, String token) throws Exception {
        return mvc.perform(put(BASE + target + "/trust-level")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    // --- the nightly job

    @Test
    void job_activityOnBothSidesOfEveryThreshold_setsTheHighestLevelMet() {
        var basic = member(days(2).plus(HOUR), 30, 5, 0);
        var shortRead = member(days(2).plus(HOUR), 29, 5, 0);
        var fewReplies = member(days(2).plus(HOUR), 30, 4, 0);
        var tooNew = member(days(2).minus(HOUR), 30, 5, 0);
        var full = member(days(10).plus(HOUR), 30, 20, 0);
        var almostReplies = member(days(10).plus(HOUR), 30, 19, 0);
        var almostDays = member(days(10).minus(HOUR), 30, 20, 0);
        var reported = member(days(10).plus(HOUR), 30, 20, 1);
        var noBasicRead = member(days(10).plus(HOUR), 29, 20, 0);

        job.execute();

        assertThat(level(basic)).isEqualTo(1);
        assertThat(level(shortRead)).isZero();
        assertThat(level(fewReplies)).isZero();
        assertThat(level(tooNew)).isZero();
        assertThat(level(full)).isEqualTo(2);
        assertThat(level(almostReplies)).isEqualTo(1);
        assertThat(level(almostDays)).isEqualTo(1);
        assertThat(level(reported)).isEqualTo(1);
        assertThat(level(noBasicRead)).isZero();
        assertThat(activity.calls).allSatisfy(ids -> assertThat(ids).hasSizeLessThanOrEqualTo(500));
    }

    @Test
    void job_levelAboveTheActivity_movesDown() {
        var fromTwo = account("ACTIVE", days(30), 2, false);
        activity.values.put(fromTwo, new MemberActivity(0, 20, 0, 0, 2, 1, 40, null));
        var fromOne = account("ACTIVE", days(30), 1, false);

        job.execute();

        assertThat(level(fromTwo)).isEqualTo(1);
        assertThat(level(fromOne)).isZero();
        assertThat(audits(fromTwo)).singleElement().satisfies(row -> {
            assertThat(row.get("actor_id")).isNull();
            assertThat(row.get("actor_label")).isEqualTo("system");
            assertThat(row.get("before_level")).isEqualTo("2");
            assertThat(row.get("after_level")).isEqualTo("1");
        });
    }

    @Test
    void job_regularLockedAndNotActiveAccounts_areSkippedAndNeverAsked() {
        var regular = account("ACTIVE", days(30), 3, false);
        var lockedLow = account("ACTIVE", days(30), 0, true);
        var lockedHigh = account("ACTIVE", days(30), 2, true);
        var pending = account("PENDING_VERIFICATION", days(30), 0, false);
        var leaving = account("DELETION_SCHEDULED", days(30), 0, false);
        var deleted = account("DELETED", days(30), 1, false);
        var skipped = List.of(regular, lockedLow, lockedHigh, pending, leaving, deleted);
        skipped.forEach(id -> activity.values.put(id, new MemberActivity(0, 100, 0, 0, 0, 30, 600, null)));

        job.execute();

        assertThat(skipped.stream().map(this::level).toList()).containsExactly(3, 0, 2, 0, 0, 1);
        assertThat(skipped.stream().mapToInt(this::events).sum()).isZero();
        assertThat(activity.calls.stream().flatMap(Set::stream)).doesNotContainAnyElementsOf(skipped);
    }

    @Test
    void job_secondRun_changesNothing() {
        var member = member(days(20), 60, 25, 0);

        job.execute();
        job.execute();

        assertThat(level(member)).isEqualTo(2);
        assertThat(events(member)).isEqualTo(1);
        assertThat(audits(member)).hasSize(1);
    }

    @Test
    void job_change_writesRowEventAndAuditInOneTransaction() {
        var member = member(days(3), 30, 5, 0);

        job.execute();

        var rowTx = jdbc.queryForObject("SELECT xmin::text FROM identity.users WHERE id = ?", String.class, member);
        var outboxTx = jdbc.queryForList(
                "SELECT DISTINCT xmin::text FROM identity.outbox_events WHERE payload->>'userId' = ?"
                        + " OR (event_type = 'identity.audit.recorded' AND payload->>'targetId' = ?)",
                String.class,
                member.toString(),
                member.toString());
        assertThat(events(member)).isEqualTo(1);
        assertThat(audits(member)).hasSize(1);
        assertThat(outboxTx).containsExactly(rowTx);
    }

    @Test
    void job_thresholdsLoweredInSiteSettings_promotesAMemberWhoDidNotQualify() {
        var member = member(days(1).plus(HOUR), 10, 2, 0);
        job.execute();
        assertThat(level(member)).isZero();

        var rows = new SiteSettingRows(jdbc, siteSettingsCache);
        rows.set("trust.level1.readMinutes", "10");
        rows.set("trust.level1.replies", "2");
        rows.set("trust.level1.accountDays", "1");
        job.execute();

        assertThat(level(member)).isEqualTo(1);
    }

    // --- the override

    @Test
    void setUserTrustLevel_lockedLevel_storesItWithEventAndAuditAndTheJobLeavesIt() throws Exception {
        var target = account("ACTIVE", days(1), 0, false);

        override(target, "{\"level\":2,\"locked\":true}", adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustLevel").value(2))
                .andExpect(jsonPath("$.trustLevelLocked").value(true));
        job.execute();

        assertThat(level(target)).isEqualTo(2);
        assertThat(locked(target)).isTrue();
        assertThat(events(target)).isEqualTo(1);
        assertThat(audits(target)).singleElement().satisfies(row -> {
            assertThat(row.get("actor_id")).isEqualTo(admin.toString());
            assertThat(row.get("before_level")).isEqualTo("0");
            assertThat(row.get("after_level")).isEqualTo("2");
            assertThat(row.get("after_locked")).isEqualTo("true");
        });
    }

    @Test
    void setUserTrustLevel_unlocked_letsTheNextRunRecompute() throws Exception {
        var target = account("ACTIVE", days(1), 2, true);

        override(target, "{\"level\":2,\"locked\":false}", adminToken()).andExpect(status().isOk());
        job.execute();

        assertThat(locked(target)).isFalse();
        assertThat(level(target)).isZero();
    }

    @Test
    void setUserTrustLevel_levelThreeUnlocked_isStoredLocked() throws Exception {
        var target = account("ACTIVE", days(1), 1, false);

        override(target, "{\"level\":3,\"locked\":false}", adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustLevel").value(3))
                .andExpect(jsonPath("$.trustLevelLocked").value(true));

        assertThat(level(target)).isEqualTo(3);
        assertThat(locked(target)).isTrue();
    }

    @Test
    void setUserTrustLevel_noChange_writesNoEventAndNoAudit() throws Exception {
        var target = account("ACTIVE", days(1), 1, true);

        override(target, "{\"level\":1,\"locked\":true}", adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustLevel").value(1));

        assertThat(events(target)).isZero();
        assertThat(audits(target)).isEmpty();
    }

    @Test
    void setUserTrustLevel_invalidBody_isValidationFailed() throws Exception {
        var target = account("ACTIVE", days(1), 0, false);

        override(target, "{\"level\":4,\"locked\":true}", adminToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        override(target, "{\"level\":-1,\"locked\":true}", adminToken()).andExpect(status().isBadRequest());
        override(target, "{\"locked\":true}", adminToken()).andExpect(status().isBadRequest());
        override(target, "{\"level\":1}", adminToken()).andExpect(status().isBadRequest());

        assertThat(level(target)).isZero();
        assertThat(events(target)).isZero();
    }

    @Test
    void setUserTrustLevel_memberOrStaffWithoutMfa_isForbidden() throws Exception {
        var target = account("ACTIVE", days(1), 0, false);
        var member = account("ACTIVE", days(1), 0, false);

        override(target, "{\"level\":3,\"locked\":true}", "Bearer " + tokens.of(member, true, true, Role.MEMBER))
                .andExpect(status().isForbidden());
        override(
                        target,
                        "{\"level\":3,\"locked\":true}",
                        "Bearer " + tokens.of(admin, true, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        override(
                        target,
                        "{\"level\":3,\"locked\":true}",
                        "Bearer " + tokens.of(member, true, true, Role.MEMBER, Role.MODERATOR))
                .andExpect(status().isForbidden());

        assertThat(level(target)).isZero();
        assertThat(audits(target)).isEmpty();
    }

    @Test
    void setUserTrustLevel_absentOrDeletedAccount_isNotFound() throws Exception {
        var deleted = account("DELETED", days(1), 0, false);

        override(UUID.randomUUID(), "{\"level\":1,\"locked\":true}", adminToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        override(deleted, "{\"level\":1,\"locked\":true}", adminToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(level(deleted)).isZero();
    }

    // --- where the level shows

    @Test
    void publicProfileAndStaffUserPage_showTheLevelAndOnlyStaffSeeTheLock() throws Exception {
        var target = account("ACTIVE", days(1), 2, true);
        var handle = jdbc.queryForObject("SELECT handle FROM identity.users WHERE id = ?", String.class, target);

        mvc.perform(get("/api/v1/public/members/" + handle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustLevel").value(2))
                .andExpect(jsonPath("$.trustLevelLocked").doesNotExist());
        mvc.perform(get(BASE + target).header("Authorization", adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustLevel").value(2))
                .andExpect(jsonPath("$.trustLevelLocked").value(true));
    }
}
