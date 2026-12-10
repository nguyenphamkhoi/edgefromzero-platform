package com.edgefromzero.identity.accountchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.identity.onetimetoken.domain.TokenPurpose;
import com.edgefromzero.identity.role.domain.RolePermissions;
import com.edgefromzero.identity.token.application.AccessTokenClaims;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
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

/** IDN-07 end to end against PostgreSQL (skipped without Docker): rows, sessions, counters, tokens, events, audit. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class AccountChangeIT extends PostgresTestBase {

    private static final String PASSWORD = "current-passphrase-1";
    private static final String NEW_PASSWORD = "a-long-new-passphrase";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private Clock clock;

    private record Member(UUID id, String email) {}

    private Member member(String status, boolean withPassword) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var email = "ac-" + s + "@example.com";
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Ada', ?, ?, 0)",
                id,
                now,
                now,
                email,
                "a_" + s.substring(0, 8),
                status,
                "ACTIVE".equals(status) ? now : null);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        if (withPassword) {
            jdbc.update(
                    "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                    id,
                    new BCryptPasswordEncoder(4).encode(PASSWORD),
                    now);
        }
        return new Member(id, email);
    }

    private UUID session(UUID userId) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, last_used_at) VALUES (?, ?, ?, ?)",
                id,
                now,
                userId,
                now);
        return id;
    }

    private String auth(UUID userId, UUID sessionId) {
        var roles = List.of(Role.MEMBER);
        return "Bearer "
                + issuer.issue(new AccessTokenClaims(
                        userId,
                        sessionId,
                        List.of("MEMBER"),
                        RolePermissions.permissionNames(roles, true, false),
                        false));
    }

    private String auth(UUID userId) {
        return auth(userId, UUID.randomUUID());
    }

    private String token(UUID userId, String newEmail, Duration lifetime) {
        var issued = OneTimeToken.issue(
                TokenPurpose.CHANGE_EMAIL, userId, "{\"newEmail\":\"" + newEmail + "\"}", clock.instant(), lifetime);
        var t = issued.token();
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, data, expires_at, created_at)"
                        + " VALUES (?, ?, ?, ?::jsonb, ?, ?)",
                t.tokenHash(),
                TokenPurpose.CHANGE_EMAIL.name(),
                userId,
                "{\"newEmail\":\"" + newEmail + "\"}",
                Timestamp.from(t.expiresAt()),
                Timestamp.from(t.createdAt()));
        return issued.raw();
    }

    private ResultActions changePassword(String auth, String current, String next) throws Exception {
        return mvc.perform(put("/api/v1/me/password")
                .header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"));
    }

    private ResultActions requestEmail(String auth, String newEmail, String current) throws Exception {
        return mvc.perform(post("/api/v1/me/email-change")
                .header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newEmail\":\"" + newEmail + "\",\"currentPassword\":\"" + current + "\"}"));
    }

    private ResultActions confirm(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/email-change/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}"));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int events(String type, String userIdField, UUID id) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = ? AND payload ->> ? = ?",
                type,
                userIdField,
                id.toString());
    }

    private int audits(String action, UUID id) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                        + " AND payload ->> 'action' = ? AND payload ->> 'targetId' = ?",
                action,
                id.toString());
    }

    private String email(UUID id) {
        return jdbc.queryForObject("SELECT email FROM identity.users WHERE id = ?", String.class, id);
    }

    @Test
    void changePassword_success_is204StoresTheNewHashKeepsOnlyTheCurrentSessionAndAudits() throws Exception {
        var m = member("ACTIVE", true);
        var keep = session(m.id());
        var other = session(m.id());
        var oldHash = jdbc.queryForObject(
                "SELECT password_hash FROM identity.credentials WHERE user_id = ?", String.class, m.id());

        changePassword(auth(m.id(), keep), PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        var newHash = jdbc.queryForObject(
                "SELECT password_hash FROM identity.credentials WHERE user_id = ?", String.class, m.id());
        assertThat(newHash).isNotEqualTo(oldHash);
        assertThat(new BCryptPasswordEncoder().matches(NEW_PASSWORD, newHash)).isTrue();
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NULL", keep))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NOT NULL", other))
                .isEqualTo(1);
        assertThat(audits("user.password-changed", m.id())).isEqualTo(1);
        assertThat(count(
                        "SELECT coalesce(max(count), 0) FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.passwordByAccount(m.id())))
                .isZero();
    }

    @Test
    void changePassword_wrongCurrentPassword_is400ChangesNothingAndCountsTheAttempt() throws Exception {
        var m = member("ACTIVE", true);
        var other = session(m.id());

        changePassword(auth(m.id()), "not-the-password", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));

        assertThat(count("SELECT count(*) FROM identity.sessions WHERE id = ? AND revoked_at IS NULL", other))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count FROM identity.attempt_counters WHERE key = ?",
                        AttemptKeys.passwordByAccount(m.id())))
                .isEqualTo(1);
        assertThat(audits("user.password-changed", m.id())).isZero();
    }

    @Test
    void changePassword_sixthWrongAttempt_is429WithRetryAfterEvenForTheRightPassword() throws Exception {
        var m = member("ACTIVE", true);
        var auth = auth(m.id());
        for (var i = 0; i < 5; i++) {
            changePassword(auth, "wrong-password-" + i, NEW_PASSWORD).andExpect(status().isBadRequest());
        }

        changePassword(auth, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void changePassword_weakNewPassword_is400PasswordTooWeak() throws Exception {
        var m = member("ACTIVE", true);

        changePassword(auth(m.id()), PASSWORD, "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_WEAK"));
    }

    @Test
    void changePassword_blankField_isValidationFailed() throws Exception {
        var m = member("ACTIVE", true);

        changePassword(auth(m.id()), "", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void changePassword_accountWithoutPassword_is409PasswordNotSet() throws Exception {
        var m = member("ACTIVE", false);

        changePassword(auth(m.id()), PASSWORD, NEW_PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_NOT_SET"));
    }

    @Test
    void changePassword_withoutToken_isUnauthorizedAndATokenOfADeletedAccountIs401() throws Exception {
        mvc.perform(put("/api/v1/me/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"a\",\"newPassword\":\"b\"}"))
                .andExpect(status().isUnauthorized());

        var m = member("ACTIVE", true);
        jdbc.update("UPDATE identity.users SET status = 'DELETED' WHERE id = ?", m.id());
        changePassword(auth(m.id()), PASSWORD, NEW_PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void requestEmail_freeAddress_is202WritesOneTokenAndOneSensitiveEventAndChangesNothingYet() throws Exception {
        var m = member("ACTIVE", true);
        var target = "free-" + UUID.randomUUID() + "@example.com";

        requestEmail(auth(m.id()), target.toUpperCase(), PASSWORD).andExpect(status().isAccepted());
        requestEmail(auth(m.id()), target, PASSWORD).andExpect(status().isAccepted());

        assertThat(email(m.id())).isEqualTo(m.email());
        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'CHANGE_EMAIL'"
                                + " AND used_at IS NULL AND expires_at > ? AND data ->> 'newEmail' = ?",
                        m.id(),
                        Timestamp.from(clock.instant()),
                        target))
                .isEqualTo(1);
        assertThat(events("identity.user.email-change-requested", "userId", m.id()))
                .isEqualTo(2);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.email-change-requested' AND sensitive = true AND payload ->> 'userId' = ?",
                        m.id().toString()))
                .isEqualTo(2);
    }

    @Test
    void requestEmail_addressOfAnotherAccount_is202WithNoTokenAndTheRepeatedEventToTheHolder() throws Exception {
        var m = member("ACTIVE", true);
        var holder = member("ACTIVE", true);

        requestEmail(auth(m.id()), holder.email(), PASSWORD).andExpect(status().isAccepted());

        assertThat(count("SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ?", m.id()))
                .isZero();
        assertThat(events("identity.user.email-change-requested", "userId", m.id()))
                .isZero();
        assertThat(events("identity.user.registration-repeated", "userId", holder.id()))
                .isEqualTo(1);
    }

    @Test
    void requestEmail_sameAddress_is400EmailUnchanged() throws Exception {
        var m = member("ACTIVE", true);

        requestEmail(auth(m.id()), m.email().toUpperCase(), PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_UNCHANGED"));
    }

    @Test
    void requestEmail_invalidAddress_isValidationFailed() throws Exception {
        var m = member("ACTIVE", true);

        requestEmail(auth(m.id()), "nope", PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void requestEmail_wrongPasswordNoPasswordAndOverTheLimit_areRefused() throws Exception {
        var m = member("ACTIVE", true);
        requestEmail(auth(m.id()), "x-" + UUID.randomUUID() + "@example.com", "wrong-password-0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        for (var i = 1; i < 5; i++) {
            requestEmail(auth(m.id()), "x-" + UUID.randomUUID() + "@example.com", "wrong-password-" + i)
                    .andExpect(status().isBadRequest());
        }
        requestEmail(auth(m.id()), "x-" + UUID.randomUUID() + "@example.com", PASSWORD)
                .andExpect(status().isTooManyRequests());

        var oauth = member("ACTIVE", false);
        requestEmail(auth(oauth.id()), "y-" + UUID.randomUUID() + "@example.com", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PASSWORD_NOT_SET"));
    }

    @Test
    void requestEmail_withoutToken_isUnauthorized() throws Exception {
        mvc.perform(post("/api/v1/me/email-change")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newEmail\":\"a@example.com\",\"currentPassword\":\"b\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void confirm_validToken_is204SwitchesTheAddressVerifiesItPublishesChangedAndAuditsWithoutAddress()
            throws Exception {
        var m = member("PENDING_VERIFICATION", true);
        var target = "new-" + UUID.randomUUID() + "@example.com";
        var raw = token(m.id(), target, Duration.ofHours(24));

        confirm(raw).andExpect(status().isNoContent());

        assertThat(email(m.id())).isEqualTo(target);
        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, m.id()))
                .isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM identity.users WHERE id = ? AND email_verified_at IS NOT NULL", m.id()))
                .isEqualTo(1);
        assertThat(events("identity.user.changed", "userId", m.id())).isEqualTo(1);
        assertThat(audits("user.email-changed", m.id())).isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload ->> 'targetId' = ? AND payload::text LIKE '%@%'",
                        m.id().toString()))
                .isZero();
    }

    @Test
    void confirm_sameTokenTwiceUnknownAndExpired_are400TokenInvalid() throws Exception {
        var m = member("ACTIVE", true);
        var raw = token(m.id(), "again-" + UUID.randomUUID() + "@example.com", Duration.ofHours(24));
        confirm(raw).andExpect(status().isNoContent());

        confirm(raw)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        confirm("unknown-token")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        var late = member("ACTIVE", true);
        var expired = token(late.id(), "late-" + UUID.randomUUID() + "@example.com", Duration.ofSeconds(-5));
        confirm(expired)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
        assertThat(email(late.id())).isEqualTo(late.email());
    }

    @Test
    void confirm_blankToken_isValidationFailed() throws Exception {
        confirm(" ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void confirm_addressTakenMeanwhile_is409EmailTakenAndTheTokenStaysUnused() throws Exception {
        var m = member("ACTIVE", true);
        var holder = member("ACTIVE", true);
        var raw = token(m.id(), holder.email(), Duration.ofHours(24));

        confirm(raw)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));

        assertThat(email(m.id())).isEqualTo(m.email());
        assertThat(count("SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND used_at IS NULL", m.id()))
                .isEqualTo(1);
        assertThat(events("identity.user.changed", "userId", m.id())).isZero();
    }

    @Test
    void confirm_twoAccountsConfirmTheSameAddressAtOnce_exactlyOneWinsTheOtherIs409() throws Exception {
        var a = member("ACTIVE", true);
        var b = member("ACTIVE", true);
        var target = "race-" + UUID.randomUUID() + "@example.com";
        var tokenA = token(a.id(), target, Duration.ofHours(24));
        var tokenB = token(b.id(), target, Duration.ofHours(24));

        var statuses = parallel(
                () -> confirm(tokenA).andReturn().getResponse().getStatus(),
                () -> confirm(tokenB).andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(204, 409);
        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", target))
                .isEqualTo(1);
    }

    @Test
    void confirm_sameTokenAtOnce_exactlyOneSucceedsAndOneEventIsWritten() throws Exception {
        var m = member("ACTIVE", true);
        var raw = token(m.id(), "once-" + UUID.randomUUID() + "@example.com", Duration.ofHours(24));

        var statuses = parallel(
                () -> confirm(raw).andReturn().getResponse().getStatus(),
                () -> confirm(raw).andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(204, 400);
        assertThat(events("identity.user.changed", "userId", m.id())).isEqualTo(1);
    }

    @SafeVarargs
    private static List<Integer> parallel(Callable<Integer>... calls) throws Exception {
        var pool = Executors.newFixedThreadPool(calls.length);
        try {
            var ready = new CountDownLatch(calls.length);
            var futures = java.util.Arrays.stream(calls)
                    .map(call -> pool.submit(() -> {
                        ready.countDown();
                        ready.await();
                        return call.call();
                    }))
                    .toList();
            var results = new java.util.ArrayList<Integer>();
            for (var future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
