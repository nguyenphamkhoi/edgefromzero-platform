package com.edgefromzero.identity.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.identity.session.application.SessionStarter;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * IDN-08 end to end against PostgreSQL (skipped without Docker): the whole redirect chain through the fake provider.
 * The test server listens on a random port because the application itself calls the fake token and user-info endpoints.
 */
@SpringBootTest(
        classes = com.edgefromzero.app.PlatformApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=", "platform.oauth.fake.enabled=true"})
@AutoConfigureMockMvc
class OAuthLoginIT extends PostgresTestBase {

    private static final String COMPLETE = "http://localhost:5183/auth/complete";
    private static final String COMPLETE_ERROR = COMPLETE + "?error=OAUTH_FAILED";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SessionStarter sessions;

    @Autowired
    private Clock clock;

    @Autowired
    private CachedSiteSettings siteSettingsCache;

    @AfterEach
    void openRegistration() {
        new SiteSettingRows(jdbc, siteSettingsCache).clear();
    }

    @BeforeEach
    void clean() {
        var mine = "SELECT id FROM identity.users WHERE created_by = 'oauth-it' OR email LIKE '%@fake.test'";
        jdbc.update("DELETE FROM identity.oauth_links WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.refresh_tokens WHERE session_id IN"
                + " (SELECT id FROM identity.sessions WHERE user_id IN (" + mine + "))");
        jdbc.update("DELETE FROM identity.sessions WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.sanctions WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.totp_factors WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.credentials WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.user_roles WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.one_time_tokens WHERE user_id IN (" + mine + ")");
        jdbc.update("DELETE FROM identity.users WHERE created_by = 'oauth-it' OR email LIKE '%@fake.test'");
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private UUID insertAccount(String email, String handle, String status, boolean password) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'oauth-it', 'oauth-it', 0, ?, ?, 'Existing', ?, ?, 0)",
                id,
                now,
                now,
                email,
                handle,
                status,
                "ACTIVE".equals(status) ? now : null);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        if (password) {
            jdbc.update(
                    "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                    id,
                    "$2a$04$abcdefghijklmnopqrstuuabcdefghijklmnopqrstuvwxyz01234",
                    now);
        }
        return id;
    }

    private void linkRow(UUID userId, String subject) {
        linkRow(userId, "fake", subject);
    }

    private void linkRow(UUID userId, String provider, String subject) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.oauth_links (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " provider, subject, email_at_link) VALUES (?, ?, ?, 'oauth-it', 'oauth-it', ?, ?, ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                userId,
                provider,
                subject,
                "x@fake.test");
    }

    private void sanction(UUID userId, String kind, java.time.Instant until) {
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'oauth-it', 'oauth-it', ?, ?, 'test', ?,"
                        + " 'oauth-it')",
                UUID.randomUUID(),
                now,
                now,
                userId,
                kind,
                until == null ? null : Timestamp.from(until));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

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

    /** The first hop: the redirect to the (fake) provider, with the cookie that holds the authorization request. */
    private record Started(String location, Cookie cookie) {}

    private Started start() throws Exception {
        var result = mvc.perform(get("/api/v1/auth/oauth/fake/start"))
                .andExpect(status().isFound())
                .andReturn();
        return new Started(result.getResponse().getHeader("Location"), cookieOf(result, "efz_oauth"));
    }

    /** The provider page's form post for one identity: the redirect back to the callback, with code and state. */
    private String pickIdentity(Started started, String identity) throws Exception {
        var loc = started.location();
        var result = mvc.perform(post("/api/v1/auth/oauth/fake/authorize")
                        .contentType("application/x-www-form-urlencoded")
                        .param("client_id", param(loc, "client_id"))
                        .param("redirect_uri", param(loc, "redirect_uri"))
                        .param("state", param(loc, "state"))
                        .param("code_challenge", param(loc, "code_challenge"))
                        .param("identity", identity))
                .andExpect(status().isFound())
                .andReturn();
        return result.getResponse().getHeader("Location");
    }

    private MvcResult callback(String callbackLocation, Cookie cookie) throws Exception {
        var request = get(pathAndQuery(callbackLocation));
        if (cookie != null) {
            request.cookie(cookie);
        }
        return mvc.perform(request).andReturn();
    }

    /** The whole flow for one test identity; returns the callback's response. */
    private MvcResult signIn(String identity) throws Exception {
        var started = start();
        return callback(pickIdentity(started, identity), started.cookie());
    }

    private static String location(MvcResult result) {
        return result.getResponse().getHeader("Location");
    }

    private static boolean hasRefreshCookie(MvcResult result) {
        var cookie = cookieOf(result, "efz_refresh");
        return cookie != null && !cookie.getValue().isEmpty();
    }

    private String accessTokenOf(UUID userId) {
        return "Bearer "
                + sessions.start(new SessionStarter.Request(userId, "it", "127.0.0.1", true))
                        .accessToken();
    }

    // ---- sign-in ---------------------------------------------------------------------------------------------

    @Test
    void callback_newVerifiedEmail_createsAccountLinkAndStartsSession() throws Exception {
        var result = signIn("alice");

        assertThat(result.getResponse().getStatus()).isEqualTo(302);
        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(hasRefreshCookie(result)).isTrue();
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        var user = jdbc.queryForMap(
                "SELECT id, handle, display_name, status, email_verified_at, trust_level FROM identity.users"
                        + " WHERE email = 'alice@fake.test'");
        var id = (UUID) user.get("id");
        assertThat(user)
                .containsEntry("handle", "alice")
                .containsEntry("display_name", "Alice Fake")
                .containsEntry("status", "ACTIVE");
        assertThat(user.get("email_verified_at")).isNotNull();
        assertThat(count("SELECT COUNT(*) FROM identity.credentials WHERE user_id = ?", id))
                .isZero();
        assertThat(jdbc.queryForList("SELECT role FROM identity.user_roles WHERE user_id = ?", String.class, id))
                .containsExactly("MEMBER");
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ? AND provider = 'fake'"
                                + " AND subject = 'fake-alice' AND email_at_link = 'alice@fake.test'",
                        id))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.sessions WHERE user_id = ? AND NOT mfa_passed", id))
                .isEqualTo(1);
        // events in the same transaction: the registration and the audit entry of the link
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.outbox_events WHERE event_type = 'identity.user.registered'"
                                + " AND payload->>'userId' = ?",
                        id.toString()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.oauth-linked' AND payload->>'targetId' = ?",
                        id.toString()))
                .isEqualTo(1);
        // the SPA's next call: refresh turns the cookie into an access token
        mvc.perform(post("/api/v1/auth/refresh").cookie(cookieOf(result, "efz_refresh")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void callback_newVerifiedEmailWhileRegistrationClosed_createsNothingAndSaysWhy() throws Exception {
        new SiteSettingRows(jdbc, siteSettingsCache).set("registration.open", "false");

        var result = signIn("alice");

        assertThat(result.getResponse().getStatus()).isEqualTo(302);
        assertThat(location(result)).isEqualTo(COMPLETE + "?error=REGISTRATION_CLOSED");
        assertThat(hasRefreshCookie(result)).isFalse();
        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email = 'alice@fake.test'"))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE subject = 'fake-alice'"))
                .isZero();
    }

    @Test
    void callback_existingAccountsWhileRegistrationClosed_stillSignIn() throws Exception {
        var linked = insertAccount("x-" + UUID.randomUUID() + "@example.com", "linked" + suffix(), "ACTIVE", true);
        linkRow(linked, "fake-alice");
        new SiteSettingRows(jdbc, siteSettingsCache).set("registration.open", "false");

        var known = signIn("alice");

        assertThat(location(known)).isEqualTo(COMPLETE);
        assertThat(hasRefreshCookie(known)).isTrue();

        var byEmail = insertAccount("bob@fake.test", "bobby" + suffix(), "ACTIVE", true);

        var linkedByEmail = signIn("bob");

        assertThat(location(linkedByEmail)).isEqualTo(COMPLETE);
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", byEmail))
                .isEqualTo(1);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 6);
    }

    @Test
    void callback_verifiedEmailOfLiveAccount_linksThatAccountWithoutNewUser() throws Exception {
        var id = insertAccount("bob@fake.test", "bobby", "ACTIVE", true);

        var result = signIn("bob");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email LIKE '%@fake.test'"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ? AND subject = 'fake-bob'", id))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.credentials WHERE user_id = ?", id))
                .isEqualTo(1); // an active account keeps its password
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.oauth-linked' AND payload->>'targetId' = ?",
                        id.toString()))
                .isEqualTo(1);
    }

    @Test
    void callback_pendingAccountWithSameEmail_isVerifiedAndLosesUnprovenPasswordAndSessions() throws Exception {
        var id = insertAccount("bob@fake.test", "squatter", "PENDING_VERIFICATION", true);
        var squatterSession = sessions.start(new SessionStarter.Request(id, "it", "10.0.0.1", false));

        var result = signIn("bob");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, id))
                .isEqualTo("ACTIVE");
        assertThat(count("SELECT COUNT(*) FROM identity.credentials WHERE user_id = ?", id))
                .isZero();
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL",
                        squatterSession.sessionId()))
                .isEqualTo(1);
    }

    @Test
    void callback_unverifiedEmailOfExistingAccount_neverLinksAndFails() throws Exception {
        var id = insertAccount("eve@fake.test", "eve_real", "ACTIVE", true);

        var result = signIn("eve");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(hasRefreshCookie(result)).isFalse();
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isZero();
    }

    @Test
    void callback_unverifiedEmailWithoutAccount_createsNothing() throws Exception {
        var result = signIn("eve");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email = 'eve@fake.test'"))
                .isZero();
    }

    @Test
    void callback_knownSubject_signsInThatAccountEvenWhenItsEmailChanged() throws Exception {
        assertThat(location(signIn("alice"))).isEqualTo(COMPLETE);
        var id = jdbc.queryForObject("SELECT id FROM identity.users WHERE email = 'alice@fake.test'", UUID.class);
        jdbc.update("UPDATE identity.users SET email = 'alice-new@fake.test' WHERE id = ?", id);

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email LIKE '%@fake.test'"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.sessions WHERE user_id = ?", id))
                .isEqualTo(2);
    }

    @Test
    void callback_handleOfEmailTaken_newAccountGetsNumberedHandle() throws Exception {
        insertAccount("someone@example.com", "alice", "ACTIVE", true);

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(jdbc.queryForObject(
                        "SELECT handle FROM identity.users WHERE email = 'alice@fake.test'", String.class))
                .isEqualTo("alice2");
    }

    @Test
    void callback_accountWithConfirmedTotp_getsMfaTicketInFragmentAndNoSession() throws Exception {
        var id = insertAccount("alice@fake.test", "alice_staff", "ACTIVE", true);
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, confirmed_at, created_at)"
                        + " VALUES (?, ?, ?, ?)",
                id,
                new byte[] {1, 2, 3},
                Timestamp.from(clock.instant()),
                Timestamp.from(clock.instant()));

        var result = signIn("alice");

        var location = location(result);
        assertThat(location).startsWith(COMPLETE + "#mfaTicket=");
        assertThat(location.substring((COMPLETE + "#mfaTicket=").length())).hasSizeGreaterThan(20);
        assertThat(hasRefreshCookie(result)).isFalse();
        assertThat(count("SELECT COUNT(*) FROM identity.sessions WHERE user_id = ?", id))
                .isZero();
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'MFA_TICKET'",
                        id))
                .isEqualTo(1);
    }

    @Test
    void callback_activelyBannedAccount_isRefusedBeforeAnySessionLikeAnyOtherFailure() throws Exception {
        var id = insertAccount("alice@fake.test", "alice_banned", "ACTIVE", true);
        sanction(id, "BAN", null);

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(hasRefreshCookie(result)).isFalse();
        assertThat(count("SELECT COUNT(*) FROM identity.sessions WHERE user_id = ?", id))
                .isZero();
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'MFA_TICKET'",
                        id))
                .isZero();
    }

    @Test
    void callback_expiredBan_doesNotRefuseTheAccount() throws Exception {
        var id = insertAccount("alice@fake.test", "alice_expired", "ACTIVE", true);
        sanction(id, "BAN", clock.instant().minusSeconds(60));

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE);
        assertThat(hasRefreshCookie(result)).isTrue();
    }

    @Test
    void callback_deletedAccountWithLink_isRefusedLikeAnyOtherFailure() throws Exception {
        var id = insertAccount("gone@example.com", "gone", "ACTIVE", false);
        linkRow(id, "fake-alice");
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", id);

        var result = signIn("alice");

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(hasRefreshCookie(result)).isFalse();
    }

    @Test
    void callback_withoutCookie_failsWithTheSameAnswer() throws Exception {
        var started = start();
        var callback = pickIdentity(started, "alice");

        var result = callback(callback, null);

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email = 'alice@fake.test'"))
                .isZero();
    }

    @Test
    void callback_tamperedState_failsWithTheSameAnswer() throws Exception {
        var started = start();
        var callback = pickIdentity(started, "alice").replaceAll("state=[^&]*", "state=forged");

        var result = callback(callback, started.cookie());

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
    }

    @Test
    void callback_providerError_failsWithTheSameAnswer() throws Exception {
        var started = start();

        var result = mvc.perform(get("/api/v1/auth/oauth/fake/callback")
                        .param("error", "access_denied")
                        .param("state", param(started.location(), "state"))
                        .cookie(started.cookie()))
                .andReturn();

        assertThat(location(result)).isEqualTo(COMPLETE_ERROR);
    }

    @Test
    void callback_codeUsedTwice_secondAttemptFails() throws Exception {
        var started = start();
        var callback = pickIdentity(started, "alice");
        assertThat(location(callback(callback, started.cookie()))).isEqualTo(COMPLETE);

        var replay = callback(callback, started.cookie());

        assertThat(location(replay)).isEqualTo(COMPLETE_ERROR);
        assertThat(count("SELECT COUNT(*) FROM identity.sessions s JOIN identity.users u ON u.id = s.user_id"
                        + " WHERE u.email = 'alice@fake.test'"))
                .isEqualTo(1);
    }

    @Test
    void callback_sameNewIdentityInParallel_createsOneAccountAndEverySignInSucceeds() throws Exception {
        var threads = 4;
        var ready = new CountDownLatch(threads);
        var go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var results = new ArrayList<java.util.concurrent.Future<String>>();
            for (var i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    var started = start();
                    var callback = pickIdentity(started, "alice");
                    ready.countDown();
                    go.await();
                    return location(callback(callback, started.cookie()));
                }));
            }
            ready.await();
            go.countDown();
            for (var result : results) {
                assertThat(result.get()).isEqualTo(COMPLETE);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(count("SELECT COUNT(*) FROM identity.users WHERE email = 'alice@fake.test'"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE subject = 'fake-alice'"))
                .isEqualTo(1);
    }

    // ---- start, providers, fake provider ---------------------------------------------------------------------

    @Test
    void start_configuredFakeProvider_redirectsWithStateAndPkce() throws Exception {
        var started = start();

        var location = started.location();
        assertThat(location).startsWith("http://localhost:5183/api/v1/auth/oauth/fake/authorize?");
        assertThat(param(location, "response_type")).isEqualTo("code");
        assertThat(param(location, "state")).isNotBlank();
        assertThat(param(location, "code_challenge_method")).isEqualTo("S256");
        assertThat(param(location, "code_challenge")).isNotBlank();
        assertThat(param(location, "redirect_uri")).isEqualTo("http://localhost:5183/api/v1/auth/oauth/fake/callback");
        assertThat(started.cookie()).isNotNull();
    }

    @Test
    void start_unconfiguredProvider_isNotFound() throws Exception {
        mvc.perform(get("/api/v1/auth/oauth/google/start"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void providers_fakeEnabled_listsOnlyTheFakeProvider() throws Exception {
        mvc.perform(get("/api/v1/public/auth/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("fake"))
                .andExpect(jsonPath("$[0].name").value("Fake"));
    }

    @Test
    void fakeAuthorize_listsIdentitiesAndRefusesUnknownRedirect() throws Exception {
        var started = start();
        var loc = started.location();

        mvc.perform(get(pathAndQuery(loc)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("alice@fake.test")));
        mvc.perform(get("/api/v1/auth/oauth/fake/authorize")
                        .param("client_id", param(loc, "client_id"))
                        .param("redirect_uri", "http://evil.example/steal"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/oauth/fake/authorize")
                        .contentType("application/x-www-form-urlencoded")
                        .param("client_id", param(loc, "client_id"))
                        .param("redirect_uri", param(loc, "redirect_uri"))
                        .param("identity", "mallory"))
                .andExpect(status().isBadRequest());
    }

    // ---- linked logins ---------------------------------------------------------------------------------------

    @Test
    void list_returnsOnlyTheMembersOwnLinks() throws Exception {
        var mine = insertAccount("mine@example.com", "mine_it", "ACTIVE", true);
        var other = insertAccount("other@example.com", "other_it", "ACTIVE", true);
        linkRow(mine, "fake-alice");
        linkRow(other, "fake-bob");

        mvc.perform(get("/api/v1/me/oauth-links").header("Authorization", accessTokenOf(mine)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].provider").value("fake"))
                .andExpect(jsonPath("$[0].linkedAt").isNotEmpty());
    }

    @Test
    void list_withoutToken_isUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/me/oauth-links")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/me/oauth-links/fake")).andExpect(status().isUnauthorized());
    }

    @Test
    void unlink_memberWithPassword_removesLinkAndAudits() throws Exception {
        var id = insertAccount("unlink@example.com", "unlink_it", "ACTIVE", true);
        linkRow(id, "fake-alice");

        mvc.perform(delete("/api/v1/me/oauth-links/fake").header("Authorization", accessTokenOf(id)))
                .andExpect(status().isNoContent());

        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isZero();
        assertThat(count(
                        "SELECT COUNT(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.oauth-unlinked' AND payload->>'targetId' = ?",
                        id.toString()))
                .isEqualTo(1);
    }

    @Test
    void unlink_accountWithoutPassword_isConflictAndKeepsLink() throws Exception {
        var id = insertAccount("nopass@example.com", "nopass_it", "ACTIVE", false);
        linkRow(id, "fake-alice");

        mvc.perform(delete("/api/v1/me/oauth-links/fake").header("Authorization", accessTokenOf(id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));

        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", id))
                .isEqualTo(1);
    }

    @Test
    void unlink_accountWithoutPasswordButAnotherLink_removesOnlyThisLink() throws Exception {
        var id = insertAccount("twolinks@example.com", "twolinks_it", "ACTIVE", false);
        linkRow(id, "fake-alice");
        linkRow(id, "google", "google-alice");

        mvc.perform(delete("/api/v1/me/oauth-links/fake").header("Authorization", accessTokenOf(id)))
                .andExpect(status().isNoContent());

        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ? AND provider = 'google'", id))
                .isEqualTo(1);
        mvc.perform(delete("/api/v1/me/oauth-links/google").header("Authorization", accessTokenOf(id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));
    }

    @Test
    void unlink_providerNotLinkedOrUnknown_isNotFound() throws Exception {
        var id = insertAccount("none@example.com", "none_it", "ACTIVE", true);
        var auth = accessTokenOf(id);

        mvc.perform(delete("/api/v1/me/oauth-links/google").header("Authorization", auth))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(delete("/api/v1/me/oauth-links/myspace").header("Authorization", auth))
                .andExpect(status().isNotFound());
    }

    @Test
    void unlink_anotherMembersLink_isNotFoundAndLeavesItAlone() throws Exception {
        var owner = insertAccount("owner@example.com", "owner_it", "ACTIVE", true);
        var intruder = insertAccount("intruder@example.com", "intruder_it", "ACTIVE", true);
        linkRow(owner, "fake-alice");

        mvc.perform(delete("/api/v1/me/oauth-links/fake").header("Authorization", accessTokenOf(intruder)))
                .andExpect(status().isNotFound());

        assertThat(count("SELECT COUNT(*) FROM identity.oauth_links WHERE user_id = ?", owner))
                .isEqualTo(1);
    }
}
