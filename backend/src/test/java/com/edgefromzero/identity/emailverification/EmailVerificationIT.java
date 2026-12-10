package com.edgefromzero.identity.emailverification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.onetimetoken.domain.OneTimeToken;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** IDN-02 end to end against PostgreSQL (skipped without Docker): rows, outbox events, expiry, limit and a race. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class EmailVerificationIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private record Pending(UUID id, String email, String token) {}

    private Pending pending(Duration lifetime) {
        var s = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        var id = UUID.randomUUID();
        var email = "v-" + s + "@example.com";
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Vee',"
                        + " 'PENDING_VERIFICATION', 0)",
                id,
                now,
                now,
                email,
                "v_" + s.substring(0, 8));
        return new Pending(id, email, token(id, lifetime));
    }

    private String token(UUID userId, Duration lifetime) {
        var issued = OneTimeToken.issue(
                com.edgefromzero.identity.onetimetoken.domain.TokenPurpose.VERIFY_EMAIL,
                userId,
                null,
                Instant.now(),
                lifetime);
        var t = issued.token();
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, expires_at, created_at)"
                        + " VALUES (?, 'VERIFY_EMAIL', ?, ?, ?)",
                t.tokenHash(),
                userId,
                Timestamp.from(t.expiresAt()),
                Timestamp.from(t.createdAt()));
        return issued.raw();
    }

    private ResultActions verify(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/verify-email")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}"));
    }

    private ResultActions resend(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/verify-email/resend")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int changedEvents(UUID id) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                        + " AND payload ->> 'userId' = ? AND payload -> 'changed' ->> 0 = 'status'",
                id.toString());
    }

    private int verificationEvents(UUID id) {
        return count(
                "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                        + " 'identity.user.verification-requested' AND sensitive = true AND payload ->> 'userId' = ?",
                id.toString());
    }

    @Test
    void verify_validToken_is204ActivatesTheAccountAndWritesOneEvent() throws Exception {
        var p = pending(Duration.ofHours(24));

        verify(p.token()).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, p.id()))
                .isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM identity.users WHERE id = ? AND email_verified_at IS NOT NULL", p.id()))
                .isEqualTo(1);
        assertThat(changedEvents(p.id())).isEqualTo(1);
    }

    @Test
    void verify_sameTokenTwice_secondIs400TokenInvalidWithNoSecondEvent() throws Exception {
        var p = pending(Duration.ofHours(24));
        verify(p.token()).andExpect(status().isNoContent());

        verify(p.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        assertThat(changedEvents(p.id())).isEqualTo(1);
    }

    @Test
    void verify_expiredToken_is400TokenInvalidAndTheAccountStaysPending() throws Exception {
        var p = pending(Duration.ofSeconds(-5));

        verify(p.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));

        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, p.id()))
                .isEqualTo("PENDING_VERIFICATION");
        assertThat(changedEvents(p.id())).isZero();
    }

    @Test
    void verify_blankAndUnknownToken_areValidationFailedAndTokenInvalid() throws Exception {
        verify("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verify("unknown")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void verify_sameTokenFromManyThreads_exactlyOneSucceeds() throws Exception {
        var p = pending(Duration.ofHours(24));
        var threads = 8;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var results = new ArrayList<Future<Integer>>();
            for (var i = 0; i < threads; i++) {
                results.add(pool.submit(
                        () -> verify(p.token()).andReturn().getResponse().getStatus()));
            }
            var ok = 0;
            var invalid = 0;
            for (var result : results) {
                var code = result.get();
                if (code == 204) {
                    ok++;
                } else if (code == 400) {
                    invalid++;
                }
            }
            assertThat(ok).isEqualTo(1);
            assertThat(invalid).isEqualTo(threads - 1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(changedEvents(p.id())).isEqualTo(1);
    }

    @Test
    void resend_pendingAccount_is202ExpiresTheOldLinkAndWritesTheEvent() throws Exception {
        var p = pending(Duration.ofHours(24));

        resend(p.email().toUpperCase()).andExpect(status().isAccepted());

        assertThat(verificationEvents(p.id())).isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND used_at IS NULL"
                                + " AND expires_at > ?",
                        p.id(),
                        Timestamp.from(Instant.now())))
                .isEqualTo(1);
        verify(p.token())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void resend_unknownVerifiedOrInvalidAddress_is202WithNoEventExceptTheInvalidOne() throws Exception {
        var p = pending(Duration.ofHours(24));
        verify(p.token()).andExpect(status().isNoContent());
        var events = count("SELECT count(*) FROM identity.outbox_events");

        resend("nobody-" + UUID.randomUUID() + "@example.com").andExpect(status().isAccepted());
        resend(p.email()).andExpect(status().isAccepted());
        resend("not-an-email")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(count("SELECT count(*) FROM identity.outbox_events")).isEqualTo(events);
    }

    @Test
    void resend_fourthRequestInTheHour_is202WithNoFourthEvent() throws Exception {
        var p = pending(Duration.ofHours(24));

        for (var i = 0; i < 5; i++) {
            resend(p.email()).andExpect(status().isAccepted());
        }

        assertThat(verificationEvents(p.id())).isEqualTo(3);
    }
}
