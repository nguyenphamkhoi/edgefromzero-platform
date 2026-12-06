package com.edgefromzero.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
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

/** IDN-01 end to end against PostgreSQL (skipped without Docker): rows, outbox events, limits and a race. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RegistrationIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String body(String email, String handle, String website) {
        return """
                {"email":"%s","password":"correct horse battery","displayName":"Bob","handle":"%s","website":%s}
                """.formatted(email, handle, website == null ? "null" : "\"" + website + "\"");
    }

    private ResultActions register(String ip, String json) throws Exception {
        return mvc.perform(post("/api/v1/auth/register")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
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
    void register_newAccount_is202AndStoresRowsAndEvents() throws Exception {
        var s = suffix();
        var email = "bob-" + s + "@example.com";

        register(ip(), body(email.toUpperCase(), "bob_" + s, null)).andExpect(status().isAccepted());

        var id = jdbc.queryForObject("SELECT id FROM identity.users WHERE email = ?", UUID.class, email);
        assertThat(jdbc.queryForObject("SELECT status FROM identity.users WHERE id = ?", String.class, id))
                .isEqualTo("PENDING_VERIFICATION");
        assertThat(count("SELECT count(*) FROM identity.user_roles WHERE user_id = ? AND role = 'MEMBER'", id))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT password_hash FROM identity.credentials WHERE user_id = ?", String.class, id))
                .startsWith("$2a$12$");
        assertThat(count(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'VERIFY_EMAIL'",
                        id))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.registered'"
                                + " AND sensitive = false AND payload ->> 'userId' = ?",
                        id.toString()))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.verification-requested' AND sensitive = true"
                                + " AND payload ->> 'userId' = ?",
                        id.toString()))
                .isEqualTo(1);
    }

    @Test
    void register_existingEmail_is202WithNoRowButTheRepeatedEvent() throws Exception {
        var s = suffix();
        var email = "dup-" + s + "@example.com";
        register(ip(), body(email, "dup_" + s, null)).andExpect(status().isAccepted());
        var users = count("SELECT count(*) FROM identity.users");

        register(ip(), body(email.toUpperCase(), "other_" + s, null)).andExpect(status().isAccepted());

        assertThat(count("SELECT count(*) FROM identity.users")).isEqualTo(users);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.registration-repeated' AND sensitive = true"
                                + " AND payload ->> 'email' = ?",
                        email))
                .isEqualTo(1);
    }

    @Test
    void register_takenHandle_is409() throws Exception {
        var s = suffix();
        register(ip(), body("one-" + s + "@example.com", "same_" + s, null)).andExpect(status().isAccepted());

        register(ip(), body("two-" + s + "@example.com", "same_" + s, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDLE_TAKEN"));

        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", "two-" + s + "@example.com"))
                .isZero();
    }

    @Test
    void register_invalidValues_areRefusedWithTheirCodes() throws Exception {
        var s = suffix();
        register(ip(), body("a-" + s + "@example.com", "admin", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HANDLE_RESERVED"));
        register(ip(), body("a-" + s + "@example.com", "Bad Handle", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HANDLE_INVALID"));
        register(ip(), body("not-an-email", "ok_" + s, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        register(ip(), "{}").andExpect(status().isBadRequest());
    }

    @Test
    void register_honeypotFilled_is202AndStoresNothing() throws Exception {
        var s = suffix();
        var events = count("SELECT count(*) FROM identity.outbox_events");

        register(ip(), body("bot-" + s + "@example.com", "bot_" + s, "http://spam.example"))
                .andExpect(status().isAccepted());

        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", "bot-" + s + "@example.com"))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.outbox_events")).isEqualTo(events);
    }

    @Test
    void register_sixthRequestFromOneIp_is429WithRetryAfter() throws Exception {
        var ip = ip();
        for (var i = 0; i < 5; i++) {
            var s = suffix();
            register(ip, body("rl-" + s + "@example.com", "rl_" + s, null)).andExpect(status().isAccepted());
        }

        register(ip, body("rl-x@example.com", "rl_x", null))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void register_sameEmailFromManyThreads_createsOneAccountAndTheOthersAreRepeats() throws Exception {
        var s = suffix();
        var email = "race-" + s + "@example.com";
        var threads = 8;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var results = new ArrayList<Future<Integer>>();
            for (var i = 0; i < threads; i++) {
                var handle = "race" + i + "_" + s.substring(0, 6);
                results.add(pool.submit(() -> register(ip(), body(email, handle, null))
                        .andReturn()
                        .getResponse()
                        .getStatus()));
            }
            for (var result : results) {
                assertThat(result.get()).isEqualTo(202);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", email))
                .isEqualTo(1);
        assertThat(count(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type ="
                                + " 'identity.user.registration-repeated' AND payload ->> 'email' = ?",
                        email))
                .isEqualTo(threads - 1);
    }
}
