package com.edgefromzero.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.domain.RefreshTokenSecret;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-14 end to end against PostgreSQL (skipped without Docker): list, revoke, ownership, audit. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class MySessionsIT extends PostgresTestBase {

    private static final String CHROME =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final String FIREFOX =
            "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:127.0) Gecko/20100101 Firefox/127.0";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Clock clock;

    @Autowired
    private ObjectMapper json;

    private UUID user() {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Rita', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                "sessions-" + s + "@example.com",
                "s_" + s.substring(0, 8),
                now);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        return id;
    }

    /** A session with one refresh token; {@code lastUsedAgo} orders the list. */
    private UUID session(UUID userId, String userAgent, String ip, Duration lastUsedAgo, Duration tokenLeft) {
        var id = UUID.randomUUID();
        var used = Timestamp.from(clock.instant().minus(lastUsedAgo));
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, user_agent, ip, last_used_at, mfa_passed)"
                        + " VALUES (?, ?, ?, ?, ?, ?, false)",
                id,
                used,
                userId,
                userAgent,
                ip,
                used);
        var secret = RefreshTokenSecret.generate();
        jdbc.update(
                "INSERT INTO identity.refresh_tokens (token_hash, session_id, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                secret.hash(),
                id,
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant().plus(tokenLeft)));
        return id;
    }

    private String bearer(UUID userId, UUID sessionId) {
        return "Bearer " + new TestTokens(issuer).ofSession(userId, sessionId, Role.MEMBER);
    }

    private boolean revoked(UUID sessionId) {
        return jdbc.queryForObject(
                        "SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL",
                        Integer.class,
                        sessionId)
                == 1;
    }

    private int auditRows(UUID userId, UUID sessionId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload::text LIKE '%session.revoked%' AND payload::text LIKE ?"
                        + " AND payload::text LIKE ?",
                Integer.class, "%" + userId + "%", "%" + sessionId + "%");
    }

    @Test
    void list_twoLiveSessionsAndDeadOnes_returnsOnlyLiveMostRecentFirstWithTheCurrentFlag() throws Exception {
        var me = user();
        var older = session(me, FIREFOX, "198.51.100.4", Duration.ofHours(5), Duration.ofDays(20));
        var newer = session(me, CHROME, "203.0.113.9", Duration.ofMinutes(1), Duration.ofDays(30));
        var revokedOne = session(me, CHROME, null, Duration.ofHours(1), Duration.ofDays(30));
        jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()),
                revokedOne);
        session(me, CHROME, null, Duration.ofDays(31), Duration.ofSeconds(-5));
        session(user(), CHROME, null, Duration.ofMinutes(2), Duration.ofDays(30));

        var body = mvc.perform(get("/api/v1/me/sessions").header("Authorization", bearer(me, newer)))
                .andReturn()
                .getResponse();

        assertThat(body.getStatus()).isEqualTo(200);
        JsonNode list = json.readTree(body.getContentAsString());
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("id").asText()).isEqualTo(newer.toString());
        assertThat(list.get(0).get("device").asText()).isEqualTo("Chrome on Windows");
        assertThat(list.get(0).get("ip").asText()).isEqualTo("203.0.113.9");
        assertThat(list.get(0).get("current").asBoolean()).isTrue();
        assertThat(list.get(1).get("id").asText()).isEqualTo(older.toString());
        assertThat(list.get(1).get("device").asText()).isEqualTo("Firefox on Linux");
        assertThat(list.get(1).get("current").asBoolean()).isFalse();
    }

    @Test
    void list_withoutToken_is401() throws Exception {
        assertThat(mvc.perform(get("/api/v1/me/sessions"))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(401);
    }

    @Test
    void revoke_ownOtherSession_is204AuditsAndItsRefreshTokenIsRefused() throws Exception {
        var me = user();
        var current = session(me, CHROME, null, Duration.ofMinutes(1), Duration.ofDays(30));
        var other = session(me, FIREFOX, null, Duration.ofHours(1), Duration.ofDays(30));
        var raw = RefreshTokenSecret.generate();
        jdbc.update(
                "INSERT INTO identity.refresh_tokens (token_hash, session_id, issued_at, expires_at) VALUES (?, ?, ?, ?)",
                raw.hash(),
                other,
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant().plus(Duration.ofDays(30))));

        var response = mvc.perform(delete("/api/v1/me/sessions/" + other).header("Authorization", bearer(me, current)))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(revoked(other)).isTrue();
        assertThat(revoked(current)).isFalse();
        assertThat(auditRows(me, other)).isEqualTo(1);
        var refresh = mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("efz_refresh", raw.raw())))
                .andReturn()
                .getResponse();
        assertThat(refresh.getStatus()).isEqualTo(401);
    }

    @Test
    void revoke_theCurrentSession_behavesAsALogoutAndClearsTheCookie() throws Exception {
        var me = user();
        var current = session(me, CHROME, null, Duration.ofMinutes(1), Duration.ofDays(30));

        var response = mvc.perform(
                        delete("/api/v1/me/sessions/" + current).header("Authorization", bearer(me, current)))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("Set-Cookie")).contains("efz_refresh=;", "Max-Age=0");
        assertThat(revoked(current)).isTrue();
    }

    @Test
    void revoke_anotherMembersSession_is404AndLeavesItLive() throws Exception {
        var me = user();
        var mine = session(me, CHROME, null, Duration.ofMinutes(1), Duration.ofDays(30));
        var theirs = session(user(), FIREFOX, null, Duration.ofMinutes(1), Duration.ofDays(30));

        var response = mvc.perform(delete("/api/v1/me/sessions/" + theirs).header("Authorization", bearer(me, mine)))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(json.readTree(response.getContentAsString()).get("code").asText())
                .isEqualTo("NOT_FOUND");
        assertThat(revoked(theirs)).isFalse();
    }

    @Test
    void revoke_unknownIdOrAlreadyRevokedTwice_is404() throws Exception {
        var me = user();
        var mine = session(me, CHROME, null, Duration.ofMinutes(1), Duration.ofDays(30));
        var other = session(me, FIREFOX, null, Duration.ofMinutes(5), Duration.ofDays(30));
        var auth = bearer(me, mine);

        assertThat(mvc.perform(delete("/api/v1/me/sessions/" + UUID.randomUUID())
                                .header("Authorization", auth))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
        assertThat(mvc.perform(delete("/api/v1/me/sessions/" + other).header("Authorization", auth))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(204);
        assertThat(mvc.perform(delete("/api/v1/me/sessions/" + other).header("Authorization", auth))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(404);
        assertThat(auditRows(me, other)).isEqualTo(1);
    }

    @Test
    void revoke_idThatIsNotAUuid_is400() throws Exception {
        var me = user();
        var response = mvc.perform(
                        delete("/api/v1/me/sessions/nope").header("Authorization", bearer(me, UUID.randomUUID())))
                .andReturn()
                .getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void revoke_withoutToken_is401() throws Exception {
        assertThat(mvc.perform(delete("/api/v1/me/sessions/" + UUID.randomUUID()))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(401);
    }
}
