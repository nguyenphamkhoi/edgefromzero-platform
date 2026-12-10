package com.edgefromzero.identity.passwordreset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** IDN-06 end to end against PostgreSQL (skipped without Docker): rows, outbox events, sessions, counters, audit. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class PasswordResetIT extends PostgresTestBase {

    private static final String PASSWORD = "a-long-new-passphrase";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private record Member(UUID id, String email) {}

    private Member member(String status) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var email = "r-" + s + "@example.com";
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Ray',"
                        + " ?, 0)",
                id,
                now,
                now,
                email,
                "r_" + s.substring(0, 8),
                status);
        return new Member(id, email);
    }

    private String token(UUID userId, TokenPurpose purpose, Duration lifetime) {
        var issued = OneTimeToken.issue(purpose, userId, null, Instant.now(), lifetime);
        var t = issued.token();
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, expires_at, created_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                t.tokenHash(),
                purpose.name(),
                userId,
                Timestamp.from(t.expiresAt()),
                Timestamp.from(t.createdAt()));
        return issued.raw();
    }

    private ResultActions send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions forgot(String email) throws Exception {
        return send("/api/v1/auth/password/forgot", "{\"email\":\"" + email + "\"}");
    }

    private ResultActions reset(String token, String password) throws Exception {
        return send(
                "/api/v1/auth/password/reset", "{\"token\":\"" + token + "\",\"newPassword\":\"" + password + "\"}");
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int resetEvents(UUID id) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                        + " 'identity.user.password-reset-requested' AND sensitive = true AND payload ->> 'userId' = ?",
                id.toString());
    }

    @Test
    void forgot_knownUnknownAndOverLimit_areAll202AndOnlyTheFirstThreeKnownWriteAnEvent() throws Exception {
        var m = member("ACTIVE");

        forgot("nobody-" + m.id() + "@example.com").andExpect(status().isAccepted());
        for (var i = 0; i < 5; i++) {
            forgot(m.email()).andExpect(status().isAccepted());
        }

        assertThat(resetEvents(m.id())).isEqualTo(3);
        assertThat(count(
                        "SELECT count FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.resetByAccount(m.id())))
                .isEqualTo(5);
    }

    @Test
    void forgot_secondRequest_expiresTheFirstLink() throws Exception {
        var m = member("ACTIVE");
        forgot(m.email()).andExpect(status().isAccepted());
        forgot(m.email()).andExpect(status().isAccepted());

        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose ="
                                + " 'RESET_PASSWORD' AND used_at IS NULL AND expires_at > ?",
                        m.id(),
                        Timestamp.from(Instant.now())))
                .isEqualTo(1);
    }

    @Test
    void forgot_invalidEmail_isValidationFailed() throws Exception {
        forgot("nope")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void reset_validToken_is204SetsThePasswordRevokesSessionsClearsTheCounterActivatesAndAudits() throws Exception {
        var m = member("PENDING_VERIFICATION");
        var sessionId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, last_used_at) VALUES (?, ?, ?, ?)",
                sessionId,
                Timestamp.from(Instant.now()),
                m.id(),
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO identity.attempt_counters (key, window_start, count) VALUES (?, ?, 4)",
                AttemptKeys.loginByAccount(m.email()),
                Timestamp.from(Instant.now()));
        var raw = token(m.id(), TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        reset(raw, PASSWORD).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM identity.credentials WHERE user_id = ?", m.id()))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, m.id()))
                .isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM identity.users WHERE id = ? AND email_verified_at IS NOT NULL", m.id()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL", sessionId))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.loginByAccount(m.email())))
                .isZero();
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload ->> 'action' = 'user.password-reset' AND payload ->> 'targetId' = ?",
                        m.id().toString()))
                .isEqualTo(1);
    }

    @Test
    void reset_sameTokenTwice_secondIs400TokenInvalid() throws Exception {
        var m = member("ACTIVE");
        var raw = token(m.id(), TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));
        reset(raw, PASSWORD).andExpect(status().isNoContent());

        reset(raw, PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void reset_expiredToken_is400TokenInvalid() throws Exception {
        var m = member("ACTIVE");
        var raw = token(m.id(), TokenPurpose.RESET_PASSWORD, Duration.ofSeconds(-5));

        reset(raw, PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        assertThat(count("SELECT count(*) FROM identity.credentials WHERE user_id = ?", m.id()))
                .isZero();
    }

    @Test
    void reset_weakPassword_is400PasswordTooWeakAndTheLinkStillWorks() throws Exception {
        var m = member("ACTIVE");
        var raw = token(m.id(), TokenPurpose.RESET_PASSWORD, Duration.ofMinutes(30));

        reset(raw, "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_WEAK"));

        reset(raw, PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void acceptInvitation_validToken_is204ActivatesTheAccountAndAnInvalidTokenIs400() throws Exception {
        var m = member("PENDING_VERIFICATION");
        var raw = token(m.id(), TokenPurpose.INVITATION, Duration.ofDays(7));

        send("/api/v1/auth/invitation/accept", "{\"token\":\"" + raw + "\",\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isNoContent());
        send("/api/v1/auth/invitation/accept", "{\"token\":\"" + raw + "\",\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, m.id()))
                .isEqualTo("ACTIVE");
    }
}
