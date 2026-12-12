package com.edgefromzero.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.admin.sitesettings.application.CachedSiteSettings;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.SiteSettingRows;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * ADM-05 slice B against PostgreSQL (skipped without Docker): with {@code registration.open} off, registering is
 * {@code 403 REGISTRATION_CLOSED} before the attempt counter; logins of existing accounts and password reset still work.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RegistrationClosedIT extends PostgresTestBase {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CachedSiteSettings cache;

    private SiteSettingRows settings;

    @BeforeEach
    void setUp() {
        settings = new SiteSettingRows(jdbc, cache);
        settings.clear();
    }

    @AfterEach
    void tearDown() {
        settings.clear();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String ip() {
        return "10.%d.%d.%d"
                .formatted(
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1,
                        (int) (Math.random() * 250) + 1);
    }

    private ResultActions send(String path, String ip, String json) throws Exception {
        return mvc.perform(post(path)
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions register(String ip, String email, String handle) throws Exception {
        return send("/api/v1/auth/register", ip, """
                {"email":"%s","password":"%s","displayName":"Bob","handle":"%s"}
                """.formatted(email, PASSWORD, handle));
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private String existingAccount() {
        var s = suffix();
        var id = UUID.randomUUID();
        var email = "closed-" + s + "@example.com";
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                        + " handle, display_name, status, email_verified_at, trust_level)"
                        + " VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Lena', 'ACTIVE', ?, 0)",
                id,
                now,
                now,
                email,
                "c_" + s.substring(0, 8),
                now);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        jdbc.update(
                "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                id,
                new BCryptPasswordEncoder(4).encode(PASSWORD),
                now);
        return email;
    }

    @Test
    void register_registrationClosed_is403BeforeTheCounterAndCreatesNothing() throws Exception {
        settings.set("registration.open", "false");
        var ip = ip();
        var email = "new-" + suffix() + "@example.com";

        register(ip, email, "n_" + suffix())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REGISTRATION_CLOSED"));

        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", email))
                .isZero();
        assertThat(count("SELECT count(*) FROM identity.attempt_counters WHERE key = ?", "register:ip:" + ip))
                .isZero();
    }

    @Test
    void register_registrationOpenAgain_isAccepted() throws Exception {
        settings.set("registration.open", "false");
        settings.set("registration.open", "true");
        var email = "open-" + suffix() + "@example.com";

        register(ip(), email, "o_" + suffix()).andExpect(status().isAccepted());

        assertThat(count("SELECT count(*) FROM identity.users WHERE email = ?", email))
                .isEqualTo(1);
    }

    @Test
    void loginAndPasswordReset_registrationClosed_stillWork() throws Exception {
        var email = existingAccount();
        settings.set("registration.open", "false");

        send("/api/v1/auth/login", ip(), "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
        send("/api/v1/auth/password/forgot", ip(), "{\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isAccepted());
    }
}
