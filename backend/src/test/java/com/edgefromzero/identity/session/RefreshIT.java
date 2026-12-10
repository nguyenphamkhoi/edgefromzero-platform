package com.edgefromzero.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.edgefromzero.identity.session.application.TokenCleanup;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.testsupport.PostgresTestBase;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** IDN-04 end to end against PostgreSQL (skipped without Docker): rotation, race, reuse, 20 parallel calls, clean-up. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RefreshIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TokenCleanup cleanup;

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

    private MvcResult refresh(String raw) throws Exception {
        var request = post("/api/v1/auth/refresh").with(r -> {
            r.setRemoteAddr("10.9.8.7");
            return r;
        });
        if (raw != null) {
            request = request.cookie(new Cookie("efz_refresh", raw));
        }
        return mvc.perform(request).andReturn();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    @Test
    void refresh_liveToken_rotatesAndStoresOnlyHashes() throws Exception {
        var l = live();

        var result = refresh(l.raw());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        var cookie = result.getResponse().getHeader("Set-Cookie");
        var next = cookie.substring("efz_refresh=".length(), cookie.indexOf(';'));
        assertThat(count(
                        "SELECT count(*) FROM identity.refresh_tokens WHERE token_hash = ? AND used_at IS NOT NULL"
                                + " AND replaced_by_hash = ?",
                        RefreshTokenSecret.hash(l.raw()),
                        RefreshTokenSecret.hash(next)))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.refresh_tokens WHERE token_hash = ? AND used_at IS NULL"
                                + " AND expires_at > ?",
                        RefreshTokenSecret.hash(next),
                        Timestamp.from(Instant.now().plus(Duration.ofDays(29)))))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND ip = '10.9.8.7'", l.sessionId()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.refresh_tokens WHERE token_hash = ?", next))
                .isZero();
    }

    @Test
    void refresh_missingUnknownAndExpiredToken_are401WithoutACookie() throws Exception {
        var l = live();
        var expired = token(l.sessionId(), Instant.now().minusSeconds(5), null);

        for (var raw : new String[] {null, "never-issued", expired}) {
            var result = refresh(raw);
            assertThat(result.getResponse().getStatus()).isEqualTo(401);
            assertThat(result.getResponse().getContentAsString()).contains("REFRESH_TOKEN_INVALID");
            assertThat(result.getResponse().getHeader("Set-Cookie")).isNull();
        }
    }

    @Test
    void refresh_usedTokenWithinTheRaceWindow_is401AndTheSessionStaysAlive() throws Exception {
        var l = live();
        assertThat(refresh(l.raw()).getResponse().getStatus()).isEqualTo(200);

        var second = refresh(l.raw());

        assertThat(second.getResponse().getStatus()).isEqualTo(401);
        assertThat(second.getResponse().getContentAsString()).contains("REFRESH_TOKEN_INVALID");
        assertThat(second.getResponse().getHeader("Set-Cookie")).isNull();
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NULL", l.sessionId()))
                .isEqualTo(1);
    }

    @Test
    void refresh_usedTokenAfterTheRaceWindow_revokesTheSessionAndWritesAnAuditEvent() throws Exception {
        var l = live();
        var first = refresh(l.raw());
        var cookie = first.getResponse().getHeader("Set-Cookie");
        var newest = cookie.substring("efz_refresh=".length(), cookie.indexOf(';'));
        jdbc.update(
                "UPDATE identity.refresh_tokens SET used_at = ? WHERE token_hash = ?",
                Timestamp.from(Instant.now().minus(Duration.ofMinutes(1))),
                RefreshTokenSecret.hash(l.raw()));

        var replay = refresh(l.raw());

        assertThat(replay.getResponse().getStatus()).isEqualTo(401);
        assertThat(replay.getResponse().getContentAsString()).contains("TOKEN_REUSED");
        assertThat(replay.getResponse().getHeader("Set-Cookie")).contains("Max-Age=0");
        assertThat(count(
                        "SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL",
                        l.sessionId()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'session.token-reused' AND payload->>'targetId' = ?",
                        l.userId().toString()))
                .isEqualTo(1);
        assertThat(refresh(newest).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refresh_revokedSessionOrDeletedAccount_is401() throws Exception {
        var l = live();
        jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE id = ?",
                Timestamp.from(Instant.now()),
                l.sessionId());
        var deletedUser = user("DELETED");
        var deletedSession = session(deletedUser, Instant.now(), null);
        var deletedToken = token(deletedSession, Instant.now().plus(Duration.ofDays(1)), null);

        assertThat(refresh(l.raw()).getResponse().getStatus()).isEqualTo(401);
        assertThat(refresh(deletedToken).getResponse().getStatus()).isEqualTo(401);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NULL", deletedSession))
                .isEqualTo(1);
    }

    @Test
    void refresh_twentyParallelCallsWithOneToken_exactlyOneSucceeds() throws Exception {
        var l = live();
        var threads = 20;
        var pool = Executors.newFixedThreadPool(threads);
        var ready = new CountDownLatch(threads);
        var go = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<MvcResult>>();
            for (var i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return refresh(l.raw());
                }));
            }
            ready.await();
            go.countDown();
            var ok = 0;
            var invalid = 0;
            for (var future : futures) {
                var response = future.get().getResponse();
                if (response.getStatus() == 200) {
                    ok++;
                } else if (response.getStatus() == 401
                        && response.getContentAsString().contains("REFRESH_TOKEN_INVALID")) {
                    invalid++;
                }
            }
            assertThat(ok).isEqualTo(1);
            assertThat(invalid).isEqualTo(threads - 1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("SELECT count(*) FROM identity.refresh_tokens WHERE session_id = ?", l.sessionId()))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NULL", l.sessionId()))
                .isEqualTo(1);
    }

    @Test
    void cleanUp_removesOnlyWhatIsPastItsGrace() {
        var userId = user("ACTIVE");
        var old = Instant.now().minus(Duration.ofDays(2));
        var idleSession = session(userId, Instant.now().minus(Duration.ofDays(31)), null);
        token(idleSession, Instant.now().plus(Duration.ofDays(1)), null);
        var revokedSession = session(userId, Instant.now(), old);
        var freshSession = session(userId, Instant.now(), null);
        var freshToken = token(freshSession, Instant.now().plus(Duration.ofDays(30)), null);
        token(freshSession, old, Instant.now().minus(Duration.ofDays(3)));
        token(revokedSession, Instant.now().plus(Duration.ofDays(1)), null);
        jdbc.update(
                "INSERT INTO identity.attempt_counters (key, window_start, count) VALUES (?, ?, 3)",
                "login:ip:old-" + userId,
                Timestamp.from(old));
        jdbc.update(
                "INSERT INTO identity.attempt_counters (key, window_start, count) VALUES (?, ?, 3)",
                "login:ip:new-" + userId,
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, expires_at, created_at)"
                        + " VALUES (?, 'VERIFY_EMAIL', ?, ?, ?)",
                RefreshTokenSecret.generate().hash(),
                userId,
                Timestamp.from(old),
                Timestamp.from(old));

        var deleted = cleanup.cleanUp();

        assertThat(deleted.sessions()).isGreaterThanOrEqualTo(2);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id IN (?, ?)", idleSession, revokedSession))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ?", freshSession))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.refresh_tokens WHERE session_id = ?", freshSession))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.refresh_tokens WHERE token_hash = ?",
                        RefreshTokenSecret.hash(freshToken)))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.attempt_counters WHERE key = ?", "login:ip:old-" + userId))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.attempt_counters WHERE key = ?", "login:ip:new-" + userId))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ?", userId))
                .isZero();
    }
}
