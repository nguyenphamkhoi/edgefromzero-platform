package com.edgefromzero.identity.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.deletion.application.DeletionJob;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * IDN-13 against PostgreSQL (skipped without Docker): request, cancel on login, the job, the freed email and the race
 * between a login and the job. Times come from the application clock, never from PostgreSQL.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
@Import(DeletionIT.PerThreadClock.class)
class DeletionIT extends PostgresTestBase {

    private static final String PASSWORD = "correct horse battery";
    private static final ThreadLocal<Instant> NOW = new ThreadLocal<>();

    /** The application clock; a test may pin it for its own thread (the race test gives two threads two instants). */
    @TestConfiguration(proxyBeanMethods = false)
    static class PerThreadClock {
        @Bean
        @Primary
        Clock deletionTestClock() {
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneId.of("UTC");
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    var pinned = NOW.get();
                    return pinned != null ? pinned : Instant.now();
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private DeletionJob job;

    @Autowired
    private FileStorage storage;

    @Autowired
    private Clock clock;

    private record Account(UUID id, String email, String handle) {}

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private Account account(boolean withPassword, Role... roles) {
        var s = suffix();
        var id = UUID.randomUUID();
        var email = "del-" + s + "@example.com";
        var handle = "d_" + s.substring(0, 8);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level, time_zone)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Del', 'ACTIVE', ?, 0, 'Europe/Berlin')",
                id,
                now,
                now,
                email,
                handle,
                now);
        for (var role : roles.length == 0 ? new Role[] {Role.MEMBER} : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        if (withPassword) {
            jdbc.update(
                    "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                    id,
                    new BCryptPasswordEncoder(4).encode(PASSWORD),
                    now);
        }
        return new Account(id, email, handle);
    }

    private UUID session(UUID user, Instant createdAt) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, last_used_at, mfa_passed)"
                        + " VALUES (?, ?, ?, ?, FALSE)",
                id,
                Timestamp.from(createdAt),
                user,
                Timestamp.from(createdAt));
        jdbc.update(
                "INSERT INTO identity.refresh_tokens (token_hash, session_id, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""),
                id,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt.plus(Duration.ofDays(30))));
        return id;
    }

    private String bearer(Account a, UUID sid, Role... roles) {
        return "Bearer "
                + new TestTokens(issuer).ofSession(a.id(), sid, roles.length == 0 ? new Role[] {Role.MEMBER} : roles);
    }

    private ResultActions requestDeletion(Account a, UUID sid, String body, Role... roles) throws Exception {
        return mvc.perform(post("/api/v1/me/deletion")
                .header("Authorization", bearer(a, sid, roles))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions login(Account a, String ip) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(a.email(), PASSWORD)));
    }

    private static String ip() {
        return "10.%d.%d.%d"
                .formatted(
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, id);
    }

    private void scheduleDirectly(UUID id, Instant due) {
        jdbc.update(
                "UPDATE identity.users SET status = 'DELETION_SCHEDULED', deletion_due_at = ? WHERE id = ?",
                Timestamp.from(due),
                id);
    }

    private void runJob() {
        while (job.execute() > 0) {
            // drains every due account, also those of other tests
        }
    }

    private int audits(UUID target, String action) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload->>'targetId' = ? AND payload->>'action' = ?",
                target.toString(),
                action);
    }

    @Test
    void request_withThePassword_schedulesRevokesSessionsClearsTheCookieAndWritesEventAndAudit() throws Exception {
        var a = account(true);
        var sid = session(a.id(), clock.instant());
        session(a.id(), clock.instant().minusSeconds(60));
        var before = clock.instant();

        var result = requestDeletion(a, sid, "{\"password\":\"%s\"}".formatted(PASSWORD))
                .andExpect(status().isAccepted())
                .andReturn();

        var due = jdbc.queryForObject(
                        "SELECT deletion_due_at FROM identity.users WHERE id = ?", Timestamp.class, a.id())
                .toInstant();
        assertThat(statusOf(a.id())).isEqualTo("DELETION_SCHEDULED");
        assertThat(due)
                .isBetween(before.plus(Duration.ofDays(7)), clock.instant().plus(Duration.ofDays(7)));
        assertThat(Instant.parse(JsonPath.read(result.getResponse().getContentAsString(), "$.deletionDueAt")))
                .isCloseTo(due, org.assertj.core.api.Assertions.within(1, java.time.temporal.ChronoUnit.MILLIS));
        assertThat(result.getResponse().getHeader("Set-Cookie"))
                .startsWith("efz_refresh=;")
                .contains("Max-Age=0");
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ? AND revoked_at IS NULL", a.id()))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.deletion-scheduled' AND sensitive AND payload->>'userId' = ?"
                                + " AND payload->>'timeZone' = 'Europe/Berlin' AND payload->>'email' = ?",
                        a.id().toString(),
                        a.email()))
                .isEqualTo(1);
        assertThat(audits(a.id(), "user.deletion-requested")).isEqualTo(1);
    }

    @Test
    void request_missingOrWrongPassword_is400AndTheSixthAttemptIs429() throws Exception {
        var a = account(true);
        var sid = session(a.id(), clock.instant());

        requestDeletion(a, sid, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        for (var i = 0; i < 4; i++) {
            requestDeletion(a, sid, "{\"password\":\"wrong-" + i + "\"}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        }

        requestDeletion(a, sid, "{\"password\":\"%s\"}".formatted(PASSWORD))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(statusOf(a.id())).isEqualTo("ACTIVE");
    }

    @Test
    void request_passwordTooLong_is400ValidationFailed() throws Exception {
        var a = account(true);

        requestDeletion(a, session(a.id(), clock.instant()), "{\"password\":\"" + "x".repeat(1025) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void request_accountWithoutPassword_needsASessionCreatedInTheLastTenMinutes() throws Exception {
        var fresh = account(false);
        var stale = account(false);
        var freshSid = session(fresh.id(), clock.instant().minus(Duration.ofMinutes(9)));
        var staleSid = session(stale.id(), clock.instant().minus(Duration.ofMinutes(11)));

        requestDeletion(stale, staleSid, "{}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RECENT_LOGIN_REQUIRED"));
        requestDeletion(fresh, freshSid, "{}").andExpect(status().isAccepted());

        assertThat(statusOf(stale.id())).isEqualTo("ACTIVE");
        assertThat(statusOf(fresh.id())).isEqualTo("DELETION_SCHEDULED");
    }

    @Test
    void request_lastAdministrator_is409AndAScheduledAdministratorStopsCounting() throws Exception {
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL"
                + " WHERE id IN (SELECT user_id FROM identity.user_roles WHERE role = 'ADMIN')");
        var first = account(true, Role.MEMBER, Role.ADMIN);
        var second = account(true, Role.MEMBER, Role.ADMIN);
        var body = "{\"password\":\"%s\"}".formatted(PASSWORD);

        requestDeletion(first, session(first.id(), clock.instant()), body, Role.MEMBER, Role.ADMIN)
                .andExpect(status().isAccepted());
        requestDeletion(second, session(second.id(), clock.instant()), body, Role.MEMBER, Role.ADMIN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMINISTRATOR"));

        assertThat(statusOf(second.id())).isEqualTo("ACTIVE");
    }

    @Test
    void login_duringTheGrace_cancelsTheDeletionAndAuditsIt() throws Exception {
        var a = account(true);
        scheduleDirectly(a.id(), clock.instant().plus(Duration.ofDays(3)));

        login(a, ip()).andExpect(status().isOk());

        assertThat(statusOf(a.id())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject(
                        "SELECT deletion_due_at FROM identity.users WHERE id = ?", Timestamp.class, a.id()))
                .isNull();
        assertThat(audits(a.id(), "user.deletion-cancelled")).isEqualTo(1);
    }

    @Test
    void login_afterTheDueDateButBeforeTheJob_isRefusedLikeADeletedAccount() throws Exception {
        var a = account(true);
        scheduleDirectly(a.id(), clock.instant().minusSeconds(5));

        login(a, ip())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        assertThat(statusOf(a.id())).isEqualTo("DELETION_SCHEDULED");
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id()))
                .isZero();
    }

    @Test
    void passwordStepWithASecondFactorOwed_cancelsNothingAndTheTotpStepDoes() throws Exception {
        var a = account(true);
        var ip = ip();
        var setupToken = JsonPath.<String>read(
                login(a, ip)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.accessToken");
        var setup = mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", "Bearer " + setupToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        var secret = com.edgefromzero.identity.totp.domain.Base32.decode(JsonPath.read(setup, "$.secret"));
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", "Bearer " + setupToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}"
                                .formatted(com.edgefromzero.identity.totp.domain.Totp.code(
                                        secret, com.edgefromzero.identity.totp.domain.Totp.stepAt(clock.instant())))))
                .andExpect(status().isOk());
        scheduleDirectly(a.id(), clock.instant().plus(Duration.ofDays(3)));

        var ticket = JsonPath.<String>read(
                login(a, ip)
                        .andExpect(jsonPath("$.mfaRequired").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.mfaTicket");

        assertThat(statusOf(a.id())).isEqualTo("DELETION_SCHEDULED");
        var code = com.edgefromzero.identity.totp.domain.Totp.code(
                secret, com.edgefromzero.identity.totp.domain.Totp.stepAt(clock.instant()) + 1);
        mvc.perform(post("/api/v1/auth/login/totp")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaTicket\":\"%s\",\"code\":\"%s\"}".formatted(ticket, code)))
                .andExpect(status().isOk());
        assertThat(statusOf(a.id())).isEqualTo("ACTIVE");
    }

    @Test
    void job_dueAccount_isAnonymisedItsRowsAndFilesGoAndTheEmailRegistersAgain() throws Exception {
        var a = account(true, Role.MEMBER, Role.AUTHOR);
        var sid = session(a.id(), clock.instant());
        var other = account(true);
        var avatar = new StorageKey("public/identity/avatars/2026/" + UUID.randomUUID() + ".png");
        var zip = new StorageKey("private/identity/exports/2026/" + UUID.randomUUID() + ".zip");
        storage.put(avatar, new ByteArrayInputStream(new byte[] {1}), 1);
        storage.put(zip, new ByteArrayInputStream(new byte[] {1, 2}), 2);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "UPDATE identity.users SET avatar_key = ?, bio = 'hi', website_url = 'https://x.example',"
                        + " last_login_at = ? WHERE id = ?",
                avatar.value(),
                now,
                a.id());
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, expires_at, created_at)"
                        + " VALUES (?, 'MFA_TICKET', ?, ?, ?)",
                "a".repeat(64),
                a.id(),
                now,
                now);
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, created_at) VALUES (?, ?, ?)",
                a.id(),
                new byte[] {1},
                now);
        jdbc.update(
                "INSERT INTO identity.recovery_codes (user_id, code_hash, created_at) VALUES (?, 'h', ?)", a.id(), now);
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN', 'r', ?, 'it',"
                        + " 'it')",
                UUID.randomUUID(),
                now,
                now,
                a.id(),
                now);
        jdbc.update(
                "INSERT INTO identity.data_exports (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " status, file_key) VALUES (?, ?, ?, 'it', 'it', ?, 'READY', ?)",
                UUID.randomUUID(),
                now,
                now,
                a.id(),
                zip.value());
        for (var key : new String[] {
            AttemptKeys.loginByAccount(a.email()),
            AttemptKeys.passwordByAccount(a.id()),
            AttemptKeys.totpByAccount(a.id()),
            AttemptKeys.totpByTicket("a".repeat(64)),
            AttemptKeys.loginByAccount(other.email())
        }) {
            jdbc.update("INSERT INTO identity.attempt_counters (key, window_start, count) VALUES (?, ?, 1)", key, now);
        }
        scheduleDirectly(a.id(), clock.instant().minusSeconds(1));
        scheduleDirectly(other.id(), clock.instant().plus(Duration.ofDays(2)));

        runJob();

        var row = jdbc.queryForMap("SELECT * FROM identity.users WHERE id = ?", a.id());
        assertThat(row.get("status")).isEqualTo("DELETED");
        assertThat(row.get("display_name")).isEqualTo("Deleted member");
        for (var column : new String[] {
            "email",
            "handle",
            "bio",
            "website_url",
            "avatar_key",
            "email_verified_at",
            "last_login_at",
            "deletion_due_at",
            "time_zone"
        }) {
            assertThat(row.get(column)).as(column).isNull();
        }
        for (var table : new String[] {
            "user_roles",
            "credentials",
            "sessions",
            "one_time_tokens",
            "totp_factors",
            "recovery_codes",
            "sanctions",
            "data_exports"
        }) {
            assertThat(count("SELECT count(*) FROM identity." + table + " WHERE user_id = ?", a.id()))
                    .as(table)
                    .isZero();
        }
        assertThat(count("SELECT count(*) FROM identity.refresh_tokens WHERE session_id = ?", sid))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.loginByAccount(a.email())))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.attempt_counters WHERE key IN (?, ?, ?)",
                        AttemptKeys.passwordByAccount(a.id()),
                        AttemptKeys.totpByAccount(a.id()),
                        AttemptKeys.totpByTicket("a".repeat(64))))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.loginByAccount(other.email())))
                .isEqualTo(1);
        assertThat(storage.exists(avatar)).isFalse();
        assertThat(storage.exists(zip)).isFalse();
        assertThat(statusOf(other.id())).isEqualTo("DELETION_SCHEDULED");
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.deleted'"
                                + " AND payload->>'userId' = ? AND NOT sensitive",
                        a.id().toString()))
                .isEqualTo(1);
        assertThat(audits(a.id(), "user.deleted")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT payload->>'actorLabel' FROM identity.outbox_events WHERE payload->>'action' ="
                                + " 'user.deleted' AND payload->>'targetId' = ?",
                        String.class,
                        a.id().toString()))
                .isEqualTo("system");

        mvc.perform(post("/api/v1/auth/register")
                        .with(request -> {
                            request.setRemoteAddr(ip());
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"correct horse battery\",\"displayName\":\"New\","
                                        .formatted(a.email())
                                + "\"handle\":\"" + a.handle() + "\"}"))
                .andExpect(status().isAccepted());
        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ? AND status <> 'DELETED'", a.email()))
                .isEqualTo(1);
    }

    @Test
    void job_dueAccountUnderAnActiveBan_waitsUntilTheBanEndsSoTheBanIsNotErased() throws Exception {
        var a = account(true);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN', 'r', 'it')",
                UUID.randomUUID(),
                now,
                now,
                a.id());
        scheduleDirectly(a.id(), clock.instant().minusSeconds(1));

        runJob();

        assertThat(statusOf(a.id())).isEqualTo("DELETION_SCHEDULED");
        assertThat(jdbc.queryForObject("SELECT email FROM identity.users WHERE id = ?", String.class, a.id()))
                .isEqualTo(a.email());
        assertThat(count("SELECT count(*) FROM identity.sanctions WHERE user_id = ?", a.id()))
                .isEqualTo(1);

        jdbc.update("UPDATE identity.sanctions SET lifted_at = ?, lifted_by = 'it' WHERE user_id = ?", now, a.id());
        runJob();

        assertThat(statusOf(a.id())).isEqualTo("DELETED");
        assertThat(count("SELECT count(*) FROM identity.sanctions WHERE user_id = ?", a.id()))
                .isZero();
    }

    @Test
    void job_runTwice_deletesOnceAndWritesOneEvent() throws Exception {
        var a = account(true);
        scheduleDirectly(a.id(), clock.instant().minusSeconds(1));

        runJob();
        runJob();

        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.deleted'"
                                + " AND payload->>'userId' = ?",
                        a.id().toString()))
                .isEqualTo(1);
    }

    @Test
    void aLoginAndTheJobOnAnAccountAtItsDueTime_haveExactlyOneOutcome() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (var round = 0; round < 6; round++) {
                var a = account(true);
                var due = clock.instant().plus(Duration.ofMinutes(1));
                scheduleDirectly(a.id(), due);
                var start = new CountDownLatch(1);
                var loginResult = pool.submit(() -> {
                    NOW.set(due.minusSeconds(1)); // the login still falls inside the grace
                    try {
                        start.await();
                        return login(a, ip()).andReturn().getResponse().getStatus();
                    } finally {
                        NOW.remove();
                    }
                });
                var jobResult = pool.submit(() -> {
                    NOW.set(due); // the job sees the account due
                    try {
                        start.await();
                        runJob();
                        return 0;
                    } finally {
                        NOW.remove();
                    }
                });
                start.countDown();
                var loginStatus = loginResult.get();
                jobResult.get();

                var statuses = new ArrayList<String>();
                statuses.add(statusOf(a.id()));
                if (loginStatus == 200) {
                    assertThat(statuses).containsExactly("ACTIVE");
                    assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id()))
                            .isEqualTo(1);
                } else {
                    assertThat(loginStatus).isEqualTo(401);
                    assertThat(statuses).containsExactly("DELETED");
                    assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id()))
                            .isZero();
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
