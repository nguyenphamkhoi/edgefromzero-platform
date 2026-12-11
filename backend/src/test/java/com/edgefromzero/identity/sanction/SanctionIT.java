package com.edgefromzero.identity.sanction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * IDN-16 against PostgreSQL (skipped without Docker): rows, the unique index, sessions revoked, outbox events, login
 * and refresh refused for a banned account, an expired ban, the staff-only part of the public profile.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class SanctionIT extends PostgresTestBase {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private record Account(UUID id, String handle, String email) {}

    private Account account(String prefix, Role... roles) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var handle = prefix + s;
        var email = handle + "@example.com";
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " 'Test', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                email,
                handle,
                now);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        jdbc.update(
                "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                id,
                new BCryptPasswordEncoder(4).encode(PASSWORD),
                now);
        return new Account(id, handle, email);
    }

    private String staffToken(Account account, Role staff) {
        return "Bearer " + new TestTokens(issuer).of(account.id(), true, true, Role.MEMBER, staff);
    }

    private static String ip() {
        return "10.%d.%d.%d"
                .formatted(
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1);
    }

    private ResultActions login(Account account) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip());
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(account.email(), PASSWORD)));
    }

    private String loginCookie(Account account) throws Exception {
        var cookie = login(account)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("Set-Cookie");
        return cookie.substring("efz_refresh=".length(), cookie.indexOf(';'));
    }

    private int refreshStatus(String raw) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("efz_refresh", raw)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private int send(String method, Account target, String kind, String token, String body) throws Exception {
        var path = "/api/v1/admin/users/" + target.id() + "/" + kind;
        var request = method.equals("POST") ? post(path) : delete(path);
        request.header("Authorization", token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private void insertSanction(Account target, String kind, Instant until, Instant liftedAt, Account issuer) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, ?,"
                        + " 'Seeded reason', ?, ?, ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                target.id(),
                kind,
                until == null ? null : Timestamp.from(until),
                liftedAt == null ? null : Timestamp.from(liftedAt),
                liftedAt == null ? null : "it",
                issuer.id().toString());
    }

    private static String until(Duration fromNow) {
        return Instant.now().plus(fromNow).toString();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int events(String type, UUID userId) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = ? AND payload->>'userId' = ?",
                type,
                userId.toString());
    }

    private int audits(String action, UUID targetId) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload->>'targetId' = ? AND payload->>'action' = ?",
                targetId.toString(),
                action);
    }

    @Test
    void ban_storesTheRowRevokesSessionsWritesEventAndAuditAndRefusesLoginAndRefresh() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        var cookie = loginCookie(target);

        assertThat(send("POST", target, "ban", staffToken(admin, Role.ADMIN), "{\"reason\":\"Spam posts\"}"))
                .isEqualTo(200);

        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND kind = 'BAN' AND reason ="
                                + " 'Spam posts' AND until IS NULL AND lifted_at IS NULL AND issued_by = ?",
                        target.id(),
                        admin.id().toString()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.sessions WHERE user_id = ? AND revoked_at IS NULL", target.id()))
                .isZero();
        assertThat(events("identity.user.banned", target.id())).isEqualTo(1);
        assertThat(audits("user.banned", target.id())).isEqualTo(1);
        assertThat(refreshStatus(cookie)).isEqualTo(401);
        login(target)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void refresh_banInsertedWithoutRevokingSessions_isRefusedAndLiftingItAllowsTheTokenAgain() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        var cookie = loginCookie(target);
        insertSanction(target, "BAN", null, null, admin);

        assertThat(refreshStatus(cookie)).isEqualTo(401);

        assertThat(send("DELETE", target, "ban", staffToken(admin, Role.ADMIN), null))
                .isEqualTo(204);
        assertThat(refreshStatus(cookie)).isEqualTo(200);
    }

    @Test
    void login_expiredBan_letsTheAccountIn() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        insertSanction(target, "BAN", Instant.now().minus(Duration.ofMinutes(5)), null, admin);

        login(target).andExpect(status().isOk());
    }

    @Test
    void ban_afterAnExpiredBan_liftsTheOldRowAsSystemAndStartsANewOne() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        insertSanction(target, "BAN", Instant.now().minus(Duration.ofMinutes(5)), null, admin);

        assertThat(send("POST", target, "ban", staffToken(admin, Role.ADMIN), "{\"reason\":\"Again\"}"))
                .isEqualTo(200);

        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND lifted_by = 'system'",
                        target.id()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND lifted_at IS NULL", target.id()))
                .isEqualTo(1);
        login(target).andExpect(status().isUnauthorized());
    }

    @Test
    void ban_twoAdministratorsAtOnce_exactlyOneSucceedsAndOneActiveRowRemains() throws Exception {
        var a = account("ada", Role.MEMBER, Role.ADMIN);
        var b = account("adb", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return send("POST", target, "ban", staffToken(a, Role.ADMIN), "{\"reason\":\"Race one\"}");
            });
            var second = pool.submit(() -> {
                start.await();
                return send("POST", target, "ban", staffToken(b, Role.ADMIN), "{\"reason\":\"Race two\"}");
            });
            start.countDown();
            assertThat(new ArrayList<>(List.of(first.get(), second.get()))).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND lifted_at IS NULL", target.id()))
                .isEqualTo(1);
        assertThat(events("identity.user.banned", target.id())).isEqualTo(1);
    }

    @Test
    void banAndMute_protectedTargetsAndConflicts_are409AndLeaveNoRows() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var otherAdmin = account("adm", Role.MEMBER, Role.ADMIN);
        var moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        var token = staffToken(admin, Role.ADMIN);

        assertThat(send("POST", admin, "ban", token, "{\"reason\":\"Myself\"}")).isEqualTo(409);
        assertThat(send("POST", otherAdmin, "ban", token, "{\"reason\":\"Other\"}"))
                .isEqualTo(409);
        assertThat(send("POST", otherAdmin, "mute", staffToken(moderator, Role.MODERATOR), body("Other", 3)))
                .isEqualTo(409);

        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id IN (?, ?)", admin.id(), otherAdmin.id()))
                .isZero();
    }

    private static String body(String reason, int days) {
        return "{\"reason\":\"%s\",\"until\":\"%s\"}".formatted(reason, until(Duration.ofDays(days)));
    }

    @Test
    void mute_storesTheRowPublishesChangedAndAuditAndKeepsLoginWorking_thenUnmuteLiftsIt() throws Exception {
        var moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        var target = account("tgt", Role.MEMBER);
        var token = staffToken(moderator, Role.MODERATOR);

        assertThat(send("POST", target, "mute", token, body("Heated argument", 3)))
                .isEqualTo(200);

        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND kind = 'MUTE' AND until IS NOT NULL"
                                + " AND lifted_at IS NULL",
                        target.id()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                                + " AND payload->>'userId' = ? AND payload->'changed'->>0 = 'mute'",
                        target.id().toString()))
                .isEqualTo(1);
        assertThat(audits("user.muted", target.id())).isEqualTo(1);
        assertThat(send("POST", target, "mute", token, body("Heated argument", 3)))
                .isEqualTo(409);
        login(target).andExpect(status().isOk());

        assertThat(send("DELETE", target, "mute", token, null)).isEqualTo(204);

        assertThat(count(
                        "SELECT count(*) FROM identity.sanctions WHERE user_id = ? AND lifted_at IS NOT NULL AND"
                                + " lifted_by = ?",
                        target.id(),
                        moderator.id().toString()))
                .isEqualTo(1);
        assertThat(audits("user.unmuted", target.id())).isEqualTo(1);
        assertThat(send("DELETE", target, "mute", token, null)).isEqualTo(404);
    }

    @Test
    void unban_liftsTheBanAndLoginWorksAgain() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var target = account("tgt", Role.MEMBER);
        var token = staffToken(admin, Role.ADMIN);
        send("POST", target, "ban", token, "{\"reason\":\"Spam posts\"}");

        assertThat(send("DELETE", target, "ban", token, null)).isEqualTo(204);

        login(target).andExpect(status().isOk());
        assertThat(audits("user.unbanned", target.id())).isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                                + " AND payload->>'userId' = ? AND payload->'changed'->>0 = 'ban'",
                        target.id().toString()))
                .isEqualTo(1);
    }

    @Test
    void publicProfile_showsSanctionsToStaffWithSanctionViewOnly() throws Exception {
        var admin = account("adm", Role.MEMBER, Role.ADMIN);
        var moderator = account("mod", Role.MEMBER, Role.MODERATOR);
        var target = account("tgt", Role.MEMBER);
        send("POST", target, "ban", staffToken(admin, Role.ADMIN), "{\"reason\":\"Spam posts\"}");
        var path = "/api/v1/public/members/" + target.handle();

        mvc.perform(get(path).header("Authorization", staffToken(moderator, Role.MODERATOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sanctions.length()").value(1))
                .andExpect(jsonPath("$.sanctions[0].kind").value("BAN"))
                .andExpect(jsonPath("$.sanctions[0].reason").value("Spam posts"))
                .andExpect(jsonPath("$.sanctions[0].issuedBy").value(admin.handle()));
        var memberToken = "Bearer " + new TestTokens(issuer).of(target.id(), true, false, Role.MEMBER);
        for (var request : List.of(get(path), get(path).header("Authorization", memberToken))) {
            mvc.perform(request)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.handle").value(target.handle()))
                    .andExpect(jsonPath("$.sanctions").doesNotExist());
        }
    }
}
