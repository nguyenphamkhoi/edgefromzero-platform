package com.edgefromzero.identity.useradmin;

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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * ADM-01 against PostgreSQL (skipped without Docker): the search filters and paging, the detail, and each action with
 * its rows, event and audit entry. The database is shared by the whole test JVM, so every search names a tag that only
 * this test's accounts carry.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class UserAdminIT extends PostgresTestBase {

    private static final String BASE = "/api/v1/admin/users";
    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Clock clock;

    private record Account(UUID id, String handle, String email) {}

    private String tag;
    private Account admin;

    @BeforeEach
    void setUp() {
        tag = "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        admin = account("adm", "Admin", "ACTIVE", true, Role.MEMBER, Role.ADMIN);
    }

    private Account account(String prefix, String displayName, String status, boolean verified, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        var handle = prefix + tag;
        var email = handle + "@example.com";
        var deleted = status.equals("DELETED");
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, ?, ?, 0)",
                id,
                now,
                now,
                deleted ? null : email,
                deleted ? null : handle,
                displayName,
                status,
                verified ? now : null);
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

    private void link(Account target, String provider, Instant at) {
        jdbc.update(
                "INSERT INTO identity.oauth_links (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " provider, subject, email_at_link) VALUES (?, ?, ?, 'test', 'test', ?, ?, ?, ?)",
                UUID.randomUUID(),
                Timestamp.from(at),
                Timestamp.from(at),
                target.id(),
                provider,
                "subject-" + UUID.randomUUID(),
                target.email());
    }

    private void sanction(Account target, String kind, Instant until, Instant liftedAt) {
        var now = Timestamp.from(clock.instant());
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
                liftedAt == null ? null : "system",
                admin.id().toString());
    }

    private String token(Account account, boolean mfa, Role... roles) {
        return "Bearer " + new TestTokens(issuer).of(account.id(), true, mfa, roles);
    }

    private String adminToken() {
        return token(admin, true, Role.MEMBER, Role.ADMIN);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", token));
    }

    private ResultActions search(String query) throws Exception {
        return send(get(BASE + "?q=" + tag + query), adminToken()).andExpect(status().isOk());
    }

    private String login(Account account) throws Exception {
        var cookie = mvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr("10.%d.%d.%d"
                                    .formatted(
                                            (int) (Math.random() * 250) + 1,
                                            (int) (Math.random() * 250) + 1,
                                            (int) (Math.random() * 250) + 1));
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(account.email(), PASSWORD)))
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

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int audits(String action, UUID targetId) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload->>'targetId' = ? AND payload->>'action' = ? AND payload->>'actorId' = ?",
                targetId.toString(),
                action,
                admin.id().toString());
    }

    // --- search ---

    @Test
    void search_qMatchesEmailAndHandlePrefixAndDisplayNameContainsCaseInsensitively() throws Exception {
        var bob = account("bob", "Robert Tester", "ACTIVE", true, Role.MEMBER);
        var other = account("zed", "Zed " + tag.toUpperCase() + " Smith", "ACTIVE", true, Role.MEMBER);

        // admin ("adm<tag>"), bob ("bob<tag>") and zed carry the tag; the handle prefix is the part before it
        send(get(BASE + "?q=bob" + tag), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(bob.id().toString()))
                .andExpect(jsonPath("$.items[0].roles[0]").value("MEMBER"));
        send(get(BASE + "?q=BOB" + tag + "@EXAMPLE"), adminToken())
                .andExpect(jsonPath("$.total").value(1));
        send(get(BASE + "?q=" + tag), adminToken())
                .andExpect(jsonPath("$.total").value(1)); // only zed: its display name contains the tag
        send(get(BASE).queryParam("q", "robert tes"), adminToken())
                .andExpect(jsonPath("$.items[?(@.id=='" + bob.id() + "')]").isNotEmpty());
        assertThat(other.id()).isNotNull();
    }

    @Test
    void search_wildcardsInQAreLiteral() throws Exception {
        send(get(BASE + "?q=%25%25"), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        send(get(BASE + "?q=__"), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void search_filtersCombineWithAndAndDeletedShowsOnlyWithStatusDeleted() throws Exception {
        var banned = account("ban", "Tag-" + tag, "ACTIVE", true, Role.MEMBER);
        var muted = account("mut", "Tag-" + tag, "ACTIVE", true, Role.MEMBER, Role.MODERATOR);
        var pending = account("pen", "Tag-" + tag, "PENDING_VERIFICATION", false, Role.MEMBER);
        var deleted = account("del", "Tag-" + tag, "DELETED", false, Role.MEMBER);
        var expired = account("exp", "Tag-" + tag, "ACTIVE", true, Role.MEMBER);
        var now = clock.instant();
        sanction(banned, "BAN", null, null);
        sanction(muted, "MUTE", now.plus(Duration.ofDays(3)), null);
        sanction(expired, "BAN", now.minus(Duration.ofDays(1)), null);

        var all = "?q=Tag-" + tag;
        send(get(BASE + all), adminToken()).andExpect(jsonPath("$.total").value(4)); // not the DELETED one
        send(get(BASE + all + "&status=DELETED"), adminToken())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(deleted.id().toString()))
                .andExpect(jsonPath("$.items[0].handle").doesNotExist());
        send(get(BASE + all + "&status=PENDING_VERIFICATION"), adminToken())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(pending.id().toString()));
        send(get(BASE + all + "&role=MODERATOR"), adminToken())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(muted.id().toString()))
                .andExpect(jsonPath("$.items[0].muted").value(true))
                .andExpect(jsonPath("$.items[0].roles.length()").value(2));
        send(get(BASE + all + "&sanction=BANNED"), adminToken())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(banned.id().toString()))
                .andExpect(jsonPath("$.items[0].banned").value(true));
        send(get(BASE + all + "&sanction=MUTED&role=MODERATOR&status=ACTIVE"), adminToken())
                .andExpect(jsonPath("$.total").value(1));
        send(get(BASE + all + "&sanction=MUTED&status=PENDING_VERIFICATION"), adminToken())
                .andExpect(jsonPath("$.total").value(0));
        // an expired ban is not an active sanction
        send(get(BASE + all + "&sanction=BANNED"), adminToken())
                .andExpect(jsonPath("$.items[?(@.id=='" + expired.id() + "')]").isEmpty());
    }

    @Test
    void search_pagesAreBoundedAndNewestFirst() throws Exception {
        for (var i = 0; i < 5; i++) {
            account("pg" + i, "Page-" + tag, "ACTIVE", true, Role.MEMBER);
        }
        var query = "?q=Page-" + tag + "&size=2";

        send(get(BASE + query + "&page=0"), adminToken())
                .andExpect(jsonPath("$.total").value(5))
                .andExpect(jsonPath("$.items.length()").value(2));
        send(get(BASE + query + "&page=2"), adminToken())
                .andExpect(jsonPath("$.items.length()").value(1));
        send(get(BASE + query + "&page=3"), adminToken())
                .andExpect(jsonPath("$.items.length()").value(0));
        send(get(BASE + "?size=101"), adminToken()).andExpect(status().isBadRequest());
    }

    @Test
    void search_notAnAdministratorWithMfa_isForbidden() throws Exception {
        var moderator = account("mod", "Mod", "ACTIVE", true, Role.MEMBER, Role.MODERATOR);

        send(get(BASE), token(moderator, true, Role.MEMBER, Role.MODERATOR)).andExpect(status().isForbidden());
        send(get(BASE), token(admin, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }

    // --- detail ---

    @Test
    void detail_showsRolesSessionsTotpStateAndSanctionHistory() throws Exception {
        var target = account("tgt", "Target", "ACTIVE", true, Role.MEMBER, Role.AUTHOR);
        login(target);
        login(target);
        var now = clock.instant();
        sanction(target, "BAN", now.minus(Duration.ofDays(9)), now.minus(Duration.ofDays(8))); // lifted
        sanction(target, "MUTE", now.plus(Duration.ofDays(2)), null); // active
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, confirmed_at, created_at)"
                        + " VALUES (?, ?, ?, ?)",
                target.id(),
                new byte[] {1, 2, 3},
                Timestamp.from(now),
                Timestamp.from(now));
        link(target, "github", now.minus(Duration.ofDays(3)));
        link(target, "google", now.minus(Duration.ofDays(1)));
        link(account("oth", "Other", "ACTIVE", true, Role.MEMBER), "github", now);

        send(get(BASE + "/" + target.id()), adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(target.email()))
                .andExpect(jsonPath("$.handle").value(target.handle()))
                .andExpect(jsonPath("$.roles.length()").value(2))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.muted").value(true))
                .andExpect(jsonPath("$.banned").value(false))
                .andExpect(jsonPath("$.emailVerifiedAt").exists())
                .andExpect(jsonPath("$.sessions.length()").value(2))
                .andExpect(jsonPath("$.sessions[0].device").exists())
                .andExpect(jsonPath("$.oauthLinks.length()").value(2))
                .andExpect(jsonPath("$.oauthLinks[0].provider").value("github"))
                .andExpect(jsonPath("$.oauthLinks[0].linkedAt").exists())
                .andExpect(jsonPath("$.oauthLinks[1].provider").value("google"))
                .andExpect(jsonPath("$.totpEnabled").value(true))
                .andExpect(jsonPath("$.sanctions.length()").value(2))
                .andExpect(jsonPath("$.sanctions[?(@.kind=='MUTE')].active").value(true))
                .andExpect(jsonPath("$.sanctions[?(@.kind=='MUTE')].issuedBy").value(admin.handle()))
                .andExpect(jsonPath("$.sanctions[?(@.kind=='BAN')].active").value(false))
                .andExpect(jsonPath("$.sanctions[?(@.kind=='BAN')].liftedBy").value("system"));
    }

    @Test
    void detail_unknownAccount_is404() throws Exception {
        send(get(BASE + "/" + UUID.randomUUID()), adminToken())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    // --- resend verification ---

    @Test
    void resendVerification_pendingAccount_is202WritesTokenEventAndAuditWithoutTheHourlyLimit() throws Exception {
        var target = account("pnd", "Pending", "PENDING_VERIFICATION", false, Role.MEMBER);

        for (var i = 0; i < 4; i++) {
            send(post(BASE + "/" + target.id() + "/verification-email"), adminToken())
                    .andExpect(status().isAccepted());
        }

        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'VERIFY_EMAIL'",
                        target.id()))
                .isEqualTo(4);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.verification-requested' AND payload->>'userId' = ?",
                        target.id().toString()))
                .isEqualTo(4);
        assertThat(audits("user.verification-resent", target.id())).isEqualTo(4);
    }

    @Test
    void resendVerification_verifiedUnknownAndNotPermitted_is409And404And403() throws Exception {
        var verified = account("vrf", "Verified", "ACTIVE", true, Role.MEMBER);
        var moderator = account("mod", "Mod", "ACTIVE", true, Role.MEMBER, Role.MODERATOR);

        send(post(BASE + "/" + verified.id() + "/verification-email"), adminToken())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_VERIFIED"));
        send(post(BASE + "/" + UUID.randomUUID() + "/verification-email"), adminToken())
                .andExpect(status().isNotFound());
        send(post(BASE + "/" + verified.id() + "/verification-email"), token(moderator, true, Role.MODERATOR))
                .andExpect(status().isForbidden());

        assertThat(audits("user.verification-resent", verified.id())).isZero();
    }

    // --- reset TOTP ---

    @Test
    void resetTotp_deletesFactorAndCodesRevokesSessionsAndAuditsThenSecondCallConflicts() throws Exception {
        var target = account("tot", "Totp", "ACTIVE", true, Role.MEMBER, Role.MODERATOR);
        var cookie = login(target);
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, confirmed_at, created_at)"
                        + " VALUES (?, ?, ?, ?)",
                target.id(),
                new byte[] {1, 2, 3},
                now,
                now);
        jdbc.update(
                "INSERT INTO identity.recovery_codes (user_id, code_hash, created_at) VALUES (?, 'h1', ?), (?, 'h2', ?)",
                target.id(),
                now,
                target.id(),
                now);

        send(delete(BASE + "/" + target.id() + "/totp"), adminToken()).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM identity.totp_factors WHERE user_id = ?", target.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.recovery_codes WHERE user_id = ?", target.id()))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.sessions WHERE user_id = ? AND revoked_at IS NULL", target.id()))
                .isZero();
        assertThat(refreshStatus(cookie)).isEqualTo(401);
        assertThat(audits("user.totp-reset", target.id())).isEqualTo(1);
        send(delete(BASE + "/" + target.id() + "/totp"), adminToken())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_NOT_ENABLED"));
        assertThat(audits("user.totp-reset", target.id())).isEqualTo(1);
    }

    @Test
    void resetTotp_unknownAndNotPermitted_is404And403() throws Exception {
        var target = account("tot", "Totp", "ACTIVE", true, Role.MEMBER);

        send(delete(BASE + "/" + UUID.randomUUID() + "/totp"), adminToken()).andExpect(status().isNotFound());
        send(delete(BASE + "/" + target.id() + "/totp"), token(target, false, Role.MEMBER))
                .andExpect(status().isForbidden());
    }

    // --- revoke sessions ---

    @Test
    void revokeSessions_endsEverySessionOfTheAccountAndAuditsWithTheAdministratorAsActor() throws Exception {
        var target = account("ses", "Sessions", "ACTIVE", true, Role.MEMBER);
        var other = account("oth", "Other", "ACTIVE", true, Role.MEMBER);
        var first = login(target);
        var second = login(target);
        var otherCookie = login(other);

        send(delete(BASE + "/" + target.id() + "/sessions"), adminToken()).andExpect(status().isNoContent());

        assertThat(refreshStatus(first)).isEqualTo(401);
        assertThat(refreshStatus(second)).isEqualTo(401);
        assertThat(refreshStatus(otherCookie)).isEqualTo(200);
        assertThat(audits("session.all-revoked", target.id())).isEqualTo(1);
        // idempotent: nothing left to revoke is still a success
        send(delete(BASE + "/" + target.id() + "/sessions"), adminToken()).andExpect(status().isNoContent());
    }

    @Test
    void revokeSessions_unknownAndNotPermitted_is404And403() throws Exception {
        var target = account("ses", "Sessions", "ACTIVE", true, Role.MEMBER);

        send(delete(BASE + "/" + UUID.randomUUID() + "/sessions"), adminToken()).andExpect(status().isNotFound());
        send(delete(BASE + "/" + target.id() + "/sessions"), token(admin, false, Role.MEMBER, Role.ADMIN))
                .andExpect(status().isForbidden());
    }
}
