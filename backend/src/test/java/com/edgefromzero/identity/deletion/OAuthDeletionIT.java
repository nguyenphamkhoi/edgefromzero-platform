package com.edgefromzero.identity.deletion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.deletion.application.DeletionJob;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.nio.charset.StandardCharsets;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * IDN-13 on the OAuth path (skipped without Docker), through IDN-08's fake provider: a login cancels a scheduled
 * deletion, an account without a password asks for deletion with a fresh session only, a login after the due date is
 * refused, and the job removes the provider link so the same provider account can register again.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "management.server.port=",
            "platform.oauth.fake.enabled=true",
            "platform.ratelimit.per-second=10000",
            "platform.ratelimit.burst=10000"
        })
@AutoConfigureMockMvc
class OAuthDeletionIT extends PostgresTestBase {

    private static final String COMPLETE = "http://localhost:5183/auth/complete";
    private static final String COMPLETE_ERROR = COMPLETE + "?error=OAUTH_FAILED";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DeletionJob job;

    @Autowired
    private Clock clock;

    @BeforeEach
    void clean() {
        var mine = "SELECT id FROM identity.users WHERE created_by = 'oauth-it' OR email LIKE '%@fake.test'";
        jdbc.update("DELETE FROM identity.oauth_links WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.one_time_tokens WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.totp_factors WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.refresh_tokens WHERE session_id IN"
                + " (SELECT id FROM identity.sessions WHERE user_id IN (" + mine + "))");
        jdbc.update("DELETE FROM identity.sessions WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.user_roles WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.users WHERE created_by = 'oauth-it' OR email LIKE '%@fake.test'");
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private static String pathAndQuery(String location) {
        var uri = URI.create(location);
        return uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
    }

    private static String param(String location, String name) {
        var value = UriComponentsBuilder.fromUriString(location)
                .build()
                .getQueryParams()
                .getFirst(name);
        return value == null ? null : UriUtils.decode(value, StandardCharsets.UTF_8);
    }

    private static Cookie cookieOf(MvcResult result, String name) {
        return result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(header -> header.startsWith(name + "="))
                .map(header -> header.substring(0, header.indexOf(';') < 0 ? header.length() : header.indexOf(';')))
                .map(pair -> new Cookie(name, pair.substring(name.length() + 1)))
                .findFirst()
                .orElse(null);
    }

    /** The whole redirect chain through the fake provider for one test identity; returns the callback's response. */
    private MvcResult signIn(String identity) throws Exception {
        var start = mvc.perform(get("/api/v1/auth/oauth/fake/start"))
                .andExpect(status().isFound())
                .andReturn();
        var loc = start.getResponse().getHeader("Location");
        var authorized = mvc.perform(post("/api/v1/auth/oauth/fake/authorize")
                        .contentType("application/x-www-form-urlencoded")
                        .param("client_id", param(loc, "client_id"))
                        .param("redirect_uri", param(loc, "redirect_uri"))
                        .param("state", param(loc, "state"))
                        .param("code_challenge", param(loc, "code_challenge"))
                        .param("identity", identity))
                .andExpect(status().isFound())
                .andReturn();
        return mvc.perform(get(pathAndQuery(authorized.getResponse().getHeader("Location")))
                        .cookie(cookieOf(start, "efz_oauth")))
                .andReturn();
    }

    private static String location(MvcResult result) {
        return result.getResponse().getHeader("Location");
    }

    private static boolean hasRefreshCookie(MvcResult result) {
        var cookie = cookieOf(result, "efz_refresh");
        return cookie != null && !cookie.getValue().isEmpty();
    }

    private UUID alice() {
        return jdbc.queryForObject("SELECT id FROM identity.users WHERE email = 'alice@fake.test'", UUID.class);
    }

    private String statusOf(UUID id) {
        return jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, id);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private void schedule(UUID id, Instant due) {
        jdbc.update(
                "UPDATE identity.users SET status = 'DELETION_SCHEDULED', deletion_due_at = ? WHERE id = ?",
                Timestamp.from(due),
                id);
    }

    private int audits(UUID target, String action) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload->>'targetId' = ? AND payload->>'action' = ?",
                target.toString(),
                action);
    }

    /** The access token of the session the OAuth login just started (refresh turns the cookie into one). */
    private String accessTokenOf(MvcResult login) throws Exception {
        var refreshed = mvc.perform(post("/api/v1/auth/refresh").cookie(cookieOf(login, "efz_refresh")))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + JsonPath.<String>read(refreshed.getResponse().getContentAsString(), "$.accessToken");
    }

    // ---- tests ---------------------------------------------------------------------------------------------

    @Test
    void oauthLogin_duringTheGrace_cancelsTheDeletionAndAuditsIt() throws Exception {
        signIn("alice");
        var id = alice();
        schedule(id, clock.instant().plus(Duration.ofDays(3)));

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(hasRefreshCookie(result)).isTrue();
        assertThat(statusOf(id)).isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM identity.users WHERE id = ? AND deletion_due_at IS NULL", id))
                .isEqualTo(1);
        assertThat(audits(id, "user.deletion-cancelled")).isEqualTo(1);
    }

    @Test
    void request_oauthOnlyAccountWithAFreshSession_isAccepted() throws Exception {
        var login = signIn("alice");
        var id = alice();
        assertThat(count("SELECT count(*) FROM identity.credentials WHERE user_id = ?", id))
                .isZero();

        mvc.perform(post("/api/v1/me/deletion")
                        .header("Authorization", accessTokenOf(login))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.deletionDueAt").isNotEmpty());

        assertThat(statusOf(id)).isEqualTo("DELETION_SCHEDULED");
    }

    @Test
    void request_oauthOnlyAccountWithAStaleSession_needsARecentLogin() throws Exception {
        var login = signIn("alice");
        var id = alice();
        var token = accessTokenOf(login);
        jdbc.update(
                "UPDATE identity.sessions SET created_at = ? WHERE user_id = ?",
                Timestamp.from(clock.instant().minus(Duration.ofMinutes(11))),
                id);

        mvc.perform(post("/api/v1/me/deletion")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RECENT_LOGIN_REQUIRED"));

        assertThat(statusOf(id)).isEqualTo("ACTIVE");
    }

    @Test
    void oauthLogin_afterTheDueDateButBeforeTheJob_failsAndCancelsNothing() throws Exception {
        signIn("alice");
        var id = alice();
        schedule(id, clock.instant().minus(Duration.ofHours(1)));
        var sessionsBefore = count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", id);

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(hasRefreshCookie(result)).isFalse();
        assertThat(statusOf(id)).isEqualTo("DELETION_SCHEDULED");
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE user_id = ?", id))
                .isEqualTo(sessionsBefore);
        assertThat(audits(id, "user.deletion-cancelled")).isZero();
    }

    @Test
    void oauthLogin_totpAccountAfterTheDueDate_getsNoMfaTicket() throws Exception {
        signIn("alice");
        var id = alice();
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, confirmed_at, created_at)"
                        + " VALUES (?, ?, ?, ?)",
                id,
                new byte[] {1, 2, 3},
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant()));
        schedule(id, clock.instant().minus(Duration.ofHours(1)));

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'MFA_TICKET'",
                        id))
                .isZero();
        assertThat(statusOf(id)).isEqualTo("DELETION_SCHEDULED");
    }

    @Test
    void job_dueAccountWithAProviderLink_deletesTheLinkSoTheProviderAccountRegistersAgain() throws Exception {
        signIn("alice");
        var id = alice();
        assertThat(count("SELECT count(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isEqualTo(1);
        schedule(id, clock.instant().minus(Duration.ofMinutes(1)));

        while (job.execute() > 0) {
            // drains every due account, also those of other tests
        }

        assertThat(statusOf(id)).isEqualTo("DELETED");
        assertThat(count("SELECT count(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isZero();
        var again = signIn("alice");
        assertThat(location(again)).isEqualTo(COMPLETE);
        assertThat(alice()).isNotEqualTo(id);
        assertThat(count("SELECT count(*) FROM identity.oauth_links WHERE subject = 'fake-alice'"))
                .isEqualTo(1);
    }
}
