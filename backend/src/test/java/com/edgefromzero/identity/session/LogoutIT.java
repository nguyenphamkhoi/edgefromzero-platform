package com.edgefromzero.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-05 end to end against PostgreSQL (skipped without Docker): logout, logout everywhere, other members untouched. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class LogoutIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private record Live(UUID userId, UUID sessionId, String raw) {}

    private UUID user(String status) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Rita', ?, ?, 0)",
                id,
                now,
                now,
                "refresh-" + s + "@example.com",
                "r_" + s.substring(0, 8),
                status,
                now);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        return id;
    }

    private UUID session(UUID userId, Instant lastUsed, Instant revokedAt) {
        var id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, last_used_at, revoked_at, mfa_passed)"
                        + " VALUES (?, ?, ?, ?, ?, false)",
                id,
                Timestamp.from(lastUsed),
                userId,
                Timestamp.from(lastUsed),
                revokedAt == null ? null : Timestamp.from(revokedAt));
        return id;
    }

    private String token(UUID sessionId, Instant expiresAt, Instant usedAt) {
        var secret = RefreshTokenSecret.generate();
        jdbc.update(
                "INSERT INTO identity.refresh_tokens (token_hash, session_id, issued_at, expires_at, used_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                secret.hash(),
                sessionId,
                Timestamp.from(Instant.now()),
                Timestamp.from(expiresAt),
                usedAt == null ? null : Timestamp.from(usedAt));
        return secret.raw();
    }

    private Live live() {
        var userId = user("ACTIVE");
        var sessionId = session(userId, Instant.now(), null);
        return new Live(userId, sessionId, token(sessionId, Instant.now().plus(Duration.ofDays(30)), null));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private boolean revoked(UUID sessionId) {
        return count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL", sessionId) == 1;
    }

    private int refreshStatus(String raw) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("efz_refresh", raw)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    void logout_liveCookie_revokesTheSessionAndALaterRefreshIsRefused() throws Exception {
        var l = live();

        var response = mvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("efz_refresh", l.raw())))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("Set-Cookie")).contains("Max-Age=0");
        assertThat(revoked(l.sessionId())).isTrue();
        assertThat(refreshStatus(l.raw())).isEqualTo(401);
    }

    @Test
    void logout_withoutOrUnknownCookieOrTwice_is204() throws Exception {
        var l = live();

        assertThat(mvc.perform(post("/api/v1/auth/logout"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(204);
        for (var raw : new String[] {"never-issued", l.raw(), l.raw()}) {
            var status = mvc.perform(post("/api/v1/auth/logout").cookie(new Cookie("efz_refresh", raw)))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            assertThat(status).isEqualTo(204);
        }
        assertThat(revoked(l.sessionId())).isTrue();
    }

    @Test
    void logoutEverywhere_twoSessions_revokesBothLeavesOthersAndAudits() throws Exception {
        var l = live();
        var second = session(l.userId(), Instant.now(), null);
        var other = live();
        var bearer = "Bearer " + new TestTokens(issuer).of(l.userId(), true, false, Role.MEMBER);

        var response = mvc.perform(delete("/api/v1/me/sessions").header("Authorization", bearer))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("Set-Cookie")).contains("Max-Age=0");
        assertThat(revoked(l.sessionId())).isTrue();
        assertThat(revoked(second)).isTrue();
        assertThat(revoked(other.sessionId())).isFalse();
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload::text LIKE '%session.all-revoked%' AND payload::text LIKE ?",
                        "%" + l.userId() + "%"))
                .isEqualTo(1);
        assertThat(refreshStatus(l.raw())).isEqualTo(401);
    }

    @Test
    void logoutEverywhere_withoutToken_is401() throws Exception {
        assertThat(mvc.perform(delete("/api/v1/me/sessions"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(401);
    }
}
