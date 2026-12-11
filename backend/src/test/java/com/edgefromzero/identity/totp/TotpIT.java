package com.edgefromzero.identity.totp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.totp.domain.Base32;
import com.edgefromzero.identity.totp.domain.Totp;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** IDN-09 end to end against PostgreSQL (skipped without Docker): setup, confirm, two-step login, recovery codes, races. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class TotpIT extends PostgresTestBase {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtDecoder decoder;

    private record Account(UUID id, String email) {}

    private Account account(String role) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var email = "totp-" + s + "@example.com";
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Tess', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                email,
                "t_" + s.substring(0, 8),
                now);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)", id, role, now);
        jdbc.update(
                "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                id,
                new BCryptPasswordEncoder(4).encode(PASSWORD),
                now);
        return new Account(id, email);
    }

    private ResultActions password(Account a, String ip) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(a.email(), PASSWORD)));
    }

    private String accessToken(Account a) throws Exception {
        var body = password(a, "10.1.1.1")
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private ResultActions second(String ticket, String code, String ip) throws Exception {
        return mvc.perform(post("/api/v1/auth/login/totp")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mfaTicket\":\"%s\",\"code\":\"%s\"}".formatted(ticket, code)));
    }

    private String ticket(Account a, String ip) throws Exception {
        var body = password(a, ip)
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.mfaTicket");
    }

    private record Enabled(byte[] secret, List<String> recoveryCodes, String auth) {}

    /** Sets up and confirms TOTP, as the member with {@code auth}. */
    private Enabled enable(Account a) throws Exception {
        var auth = accessToken(a);
        var setup = mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        var secret = Base32.decode(JsonPath.read(setup, "$.secret"));
        var confirm = mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}".formatted(Totp.code(secret, Totp.stepAt(Instant.now())))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(10))
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> codes = JsonPath.read(confirm, "$.recoveryCodes");
        return new Enabled(secret, codes, auth);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void setupAndConfirm_storeEncryptedSecretHashedCodesAndAudit() throws Exception {
        var a = account("MEMBER");

        var enabled = enable(a);

        var stored = jdbc.queryForObject(
                "SELECT secret_encrypted FROM identity.totp_factors WHERE user_id = ?", byte[].class, a.id());
        assertThat(stored).hasSize(12 + 20 + 16);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain(new String(enabled.secret(), java.nio.charset.StandardCharsets.ISO_8859_1));
        assertThat(jdbc.queryForList(
                        "SELECT code_hash FROM identity.recovery_codes WHERE user_id = ?", String.class, a.id()))
                .hasSize(10)
                .allMatch(hash ->
                        hash.startsWith("$2") && !enabled.recoveryCodes().contains(hash));
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.sessions WHERE user_id = ? AND mfa_passed",
                        Integer.class,
                        a.id()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.totp-enabled' AND payload->>'targetId' = ?",
                        a.id().toString()))
                .isEqualTo(1);
        mvc.perform(get("/api/v1/me/totp").header("Authorization", enabled.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.recoveryCodesLeft").value(10));
        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", enabled.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_ALREADY_ENABLED"));
    }

    @Test
    void login_withTotpOn_needsTheTicketAndACodeAndTheTokenHasMfa() throws Exception {
        var a = account("MEMBER");
        var enabled = enable(a);
        var ticket = ticket(a, "10.2.2.2");
        var later = Totp.code(enabled.secret(), Totp.stepAt(Instant.now()) + 1);

        var body = second(ticket, later, "10.2.2.2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(decoder.decode(JsonPath.read(body, "$.accessToken")).getClaimAsBoolean("mfa"))
                .isTrue();
        second(ticket, later, "10.2.2.2")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_TICKET_INVALID"));
    }

    @Test
    void login_bannedAccountWithAValidCode_isRefusedLikeAWrongPasswordAndStartsNoSession() throws Exception {
        var a = account("MEMBER");
        var enabled = enable(a);
        var ticket = ticket(a, "10.6.6.6");
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN',"
                        + " 'Seeded reason', NULL, NULL, NULL, ?)",
                UUID.randomUUID(),
                now,
                now,
                a.id(),
                a.id().toString());
        var sessions = count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id());
        var later = Totp.code(enabled.secret(), Totp.stepAt(Instant.now()) + 1);

        second(ticket, later, "10.6.6.6")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", a.id()))
                .isEqualTo(sessions);
    }

    @Test
    void login_recoveryCode_worksOnceAndIsMarkedUsed() throws Exception {
        var a = account("MEMBER");
        var enabled = enable(a);
        var code = enabled.recoveryCodes().get(0);

        second(ticket(a, "10.3.3.3"), code, "10.3.3.3").andExpect(status().isOk());
        second(ticket(a, "10.3.3.3"), code, "10.3.3.3")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_CODE_INVALID"));

        assertThat(count(
                        "SELECT count(*) FROM identity.recovery_codes WHERE user_id = ? AND used_at IS NOT NULL",
                        a.id()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.recovery-code-used' AND payload->>'targetId' = ?",
                        a.id().toString()))
                .isEqualTo(1);
    }

    @Test
    void login_sixthWrongCodeOnATicket_is429() throws Exception {
        var a = account("MEMBER");
        enable(a);
        var ticket = ticket(a, "10.4.4.4");

        for (var i = 0; i < 5; i++) {
            second(ticket, "000000", "10.4.4.4").andExpect(status().isUnauthorized());
        }
        second(ticket, "000000", "10.4.4.4").andExpect(status().isTooManyRequests());
    }

    @Test
    void login_sameCodeFromManyThreads_startsOneSession() throws Exception {
        var a = account("MEMBER");
        var enabled = enable(a);
        var code = Totp.code(enabled.secret(), Totp.stepAt(Instant.now()) + 1);
        var tickets = new ArrayList<String>();
        for (var i = 0; i < 6; i++) {
            tickets.add(ticket(a, "10.5.5." + (i + 1)));
        }
        var pool = Executors.newFixedThreadPool(tickets.size());
        var start = new CountDownLatch(1);
        var futures = new ArrayList<java.util.concurrent.Future<Integer>>();
        for (var i = 0; i < tickets.size(); i++) {
            var ticket = tickets.get(i);
            var ip = "10.5.5." + (i + 1);
            futures.add(pool.submit(() -> {
                start.await();
                return second(ticket, code, ip).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        var ok = 0;
        for (var future : futures) {
            if (future.get() == 200) {
                ok++;
            }
        }
        pool.shutdown();

        assertThat(ok).isEqualTo(1);
    }

    @Test
    void disable_memberWithCode_removesFactorAndCodes_staffIsRefused() throws Exception {
        var member = account("MEMBER");
        var enabled = enable(member);

        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", enabled.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MFA_CODE_INVALID"));
        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", enabled.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}"
                                .formatted(enabled.recoveryCodes().get(1))))
                .andExpect(status().isNoContent());
        assertThat(count("SELECT count(*) FROM identity.totp_factors WHERE user_id = ?", member.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.recovery_codes WHERE user_id = ?", member.id()))
                .isZero();
        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", enabled.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"000000\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_NOT_ENABLED"));

        var staff = account("MODERATOR");
        var staffEnabled = enable(staff);
        mvc.perform(delete("/api/v1/me/totp")
                        .header("Authorization", staffEnabled.auth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\"}"
                                .formatted(staffEnabled.recoveryCodes().get(0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_REQUIRED_FOR_STAFF"));
    }

    @Test
    void setup_withoutTheRightPassword_isRefusedAndStartsNothing() throws Exception {
        var a = account("MEMBER");
        var auth = accessToken(a);

        mvc.perform(post("/api/v1/me/totp/setup").header("Authorization", auth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"not the password\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));

        assertThat(count("SELECT count(*) FROM identity.totp_factors WHERE user_id = ?", a.id()))
                .isZero();
    }

    @Test
    void confirm_endsTheOtherSessionsOfTheMemberAndKeepsTheCurrentOne() throws Exception {
        var a = account("MEMBER");
        var otherDevice = accessToken(a); // a second session, which a thief with its token could be holding
        var enabled = enable(a);

        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ? AND revoked_at IS NULL", a.id()))
                .isEqualTo(1);
        assertThat(otherDevice).isNotEqualTo(enabled.auth());
        mvc.perform(get("/api/v1/me/totp").header("Authorization", enabled.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void confirm_withoutSetupOrUnauthenticated_isRefused() throws Exception {
        var a = account("MEMBER");

        mvc.perform(post("/api/v1/me/totp/confirm")
                        .header("Authorization", accessToken(a))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOTP_NOT_PENDING"));
        mvc.perform(post("/api/v1/me/totp/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void staffAccountWithoutTotp_getsMfaFalseTokenThatReachesOnlySetup() throws Exception {
        var staff = account("ADMIN");
        var auth = accessToken(staff);

        mvc.perform(post("/api/v1/me/totp/setup")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", auth))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
    }
}
