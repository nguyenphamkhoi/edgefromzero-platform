package com.edgefromzero.identity.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.login.application.MfaRequirement;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** IDN-03 end to end against PostgreSQL (skipped without Docker): rows, cookie, claims, limits and a parallel guess. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
@Import(LoginIT.TotpAccounts.class)
class LoginIT extends PostgresTestBase {

    private static final String PASSWORD = "correct horse battery";
    private static final Set<UUID> TOTP = ConcurrentHashMap.newKeySet();

    /** IDN-09 owns the real check; here the accounts that "have TOTP" are listed by the test. */
    @TestConfiguration(proxyBeanMethods = false)
    static class TotpAccounts {
        @Bean
        @Primary
        MfaRequirement testMfaRequirement() {
            return TOTP::contains;
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtDecoder decoder;

    private record Account(UUID id, String email) {}

    private Account account(String status, boolean verified, String role, boolean withPassword) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var email = "login-" + s + "@example.com";
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Lena', ?, ?, 0)",
                id,
                now,
                now,
                email,
                "l_" + s.substring(0, 8),
                status,
                verified ? now : null);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)", id, role, now);
        if (withPassword) {
            jdbc.update(
                    "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                    id,
                    new BCryptPasswordEncoder(4).encode(PASSWORD),
                    now);
        }
        return new Account(id, email);
    }

    private ResultActions login(String ip, String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .header("User-Agent", "IT-Agent/1.0")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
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

    @Test
    void login_correctPassword_startsASessionSetsTheCookieAndStoresOnlyHashes() throws Exception {
        var a = account("ACTIVE", true, "MEMBER", true);

        var result = login(ip(), a.email().toUpperCase(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();

        var body = result.getResponse().getContentAsString();
        var jwt = decoder.decode(com.jayway.jsonpath.JsonPath.read(body, "$.accessToken"));
        assertThat(jwt.getSubject()).isEqualTo(a.id().toString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("MEMBER");
        assertThat(jwt.getClaimAsStringList("perms")).containsExactly("FORUM_PARTICIPATE", "JOURNAL_USE");
        assertThat(jwt.getClaimAsBoolean("mfa")).isFalse();
        var cookie = result.getResponse().getHeader("Set-Cookie");
        assertThat(cookie)
                .startsWith("efz_refresh=")
                .contains("Path=/api/v1/auth", "Max-Age=2592000", "HttpOnly", "Secure", "SameSite=Lax");
        var raw = cookie.substring("efz_refresh=".length(), cookie.indexOf(';'));
        assertThat(count("SELECT count(*) FROM identity.refresh_tokens WHERE token_hash = ?", raw))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.refresh_tokens r JOIN identity.sessions s ON s.id = r.session_id"
                                + " WHERE r.token_hash = ? AND s.user_id = ? AND s.id = ?::uuid AND s.user_agent ="
                                + " 'IT-Agent/1.0' AND s.mfa_passed = false AND s.revoked_at IS NULL",
                        RefreshTokenSecret.hash(raw),
                        a.id(),
                        jwt.getClaimAsString("sid")))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.users WHERE id = ? AND last_login_at IS NOT NULL", a.id()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE payload::text LIKE ?",
                        "%" + a.email() + "%"))
                .isZero();
    }

    @Test
    void login_unverifiedAccount_getsATokenWithoutForumAndJournalPermissions() throws Exception {
        var a = account("PENDING_VERIFICATION", false, "MEMBER", true);

        var body = login(ip(), a.email(), PASSWORD)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        var jwt = decoder.decode(com.jayway.jsonpath.JsonPath.read(body, "$.accessToken"));
        assertThat(jwt.getClaimAsStringList("perms")).doesNotContain("FORUM_PARTICIPATE", "JOURNAL_USE");
    }

    @Test
    void login_unknownEmailWrongPasswordNoCredentialAndDeletedAccount_getTheSame401() throws Exception {
        var ok = account("ACTIVE", true, "MEMBER", true);
        var oauthOnly = account("ACTIVE", true, "MEMBER", false);
        var deleted = account("ACTIVE", true, "MEMBER", true);
        jdbc.update("UPDATE identity.users SET status = 'DELETED' WHERE id = ?", deleted.id());
        var bodies = new ArrayList<String>();
        for (var email : new String[] {"nobody-" + UUID.randomUUID() + "@example.com", ok.email(), oauthOnly.email()}) {
            bodies.add(login(ip(), email, email.equals(ok.email()) ? "wrong password" : PASSWORD)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString());
        }
        bodies.add(login(ip(), deleted.email(), PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn()
                .getResponse()
                .getContentAsString());

        assertThat(bodies.stream()
                        .map(b -> com.jayway.jsonpath.JsonPath.<String>read(b, "$.detail"))
                        .distinct())
                .hasSize(1);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", ok.id()))
                .isZero();
    }

    @Test
    void login_validationErrors_are400() throws Exception {
        login(ip(), "not-an-email", PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void login_sixthWrongPasswordForOneAccount_is429WithRetryAfterEvenWithTheRightPassword() throws Exception {
        var a = account("ACTIVE", true, "MEMBER", true);
        for (var i = 0; i < 5; i++) {
            login(ip(), a.email(), "wrong password").andExpect(status().isUnauthorized());
        }

        login(ip(), a.email(), PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void login_sixthAttemptFromOneIp_is429() throws Exception {
        var ip = ip();
        for (var i = 0; i < 5; i++) {
            login(ip, "nobody-" + UUID.randomUUID() + "@example.com", "wrong password")
                    .andExpect(status().isUnauthorized());
        }

        login(ip, "other-" + UUID.randomUUID() + "@example.com", "wrong password")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void login_success_resetsTheAccountCounterAndGivesOneIpAttemptBack() throws Exception {
        var a = account("ACTIVE", true, "MEMBER", true);
        var ip = ip();
        for (var i = 0; i < 3; i++) {
            login(ip, a.email(), "wrong password").andExpect(status().isUnauthorized());
        }

        login(ip, a.email(), PASSWORD).andExpect(status().isOk());

        assertThat(count(
                        "SELECT count(*) FROM identity.attempt_counters WHERE key LIKE 'login:acct:%' AND key = ?",
                        com.edgefromzero.identity.attempt.domain.AttemptKeys.loginByAccount(a.email())))
                .isZero();
        assertThat(count(
                        "SELECT count FROM identity.attempt_counters WHERE key = ?",
                        com.edgefromzero.identity.attempt.domain.AttemptKeys.loginByIp(ip)))
                .isEqualTo(3);
        for (var i = 0; i < 2; i++) { // five failures per account are allowed again; the IP has two left
            login(ip, a.email(), "wrong password").andExpect(status().isUnauthorized());
        }
    }

    @Test
    void login_accountWithConfirmedTotp_getsATicketAndNoCookieOrSession() throws Exception {
        var a = account("ACTIVE", true, "ADMIN", true);
        TOTP.add(a.id());

        var result = login(ip(), a.email(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.mfaTicket").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn();

        assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id()))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'MFA_TICKET'"
                                + " AND used_at IS NULL AND expires_at <= ?",
                        a.id(),
                        Timestamp.from(Instant.now().plus(Duration.ofMinutes(5)).plusSeconds(5))))
                .isEqualTo(1);
    }

    @Test
    void login_twentyParallelWrongPasswords_atMostFiveAreCheckedTheRestAre429() throws Exception {
        var a = account("ACTIVE", true, "MEMBER", true);
        var pool = Executors.newFixedThreadPool(20);
        var start = new CountDownLatch(1);
        try {
            var results = new ArrayList<Future<Integer>>();
            for (var i = 0; i < 20; i++) {
                var ip = ip();
                results.add(pool.submit(() -> {
                    start.await();
                    return login(ip, a.email(), "wrong password")
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            start.countDown();
            var unauthorized = 0;
            var limited = 0;
            for (var result : results) {
                var code = result.get();
                if (code == 401) {
                    unauthorized++;
                } else if (code == 429) {
                    limited++;
                }
            }
            assertThat(unauthorized).isEqualTo(5);
            assertThat(limited).isEqualTo(15);
        } finally {
            pool.shutdownNow();
        }
    }
}
