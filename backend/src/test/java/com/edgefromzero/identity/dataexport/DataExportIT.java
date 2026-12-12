package com.edgefromzero.identity.dataexport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.common.storage.StorageKey;
import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.dataexport.application.BuildExport;
import com.edgefromzero.identity.dataexport.application.ExportCleanup;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-12 against PostgreSQL (skipped without Docker): request, job, ZIP, single-use download, clean-up. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class DataExportIT extends PostgresTestBase {

    private static final String HASH_MARKER = "$2a$10$ThisIsAPasswordHashThatMustNeverLeave";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    @Autowired
    private BuildExport builder;

    @Autowired
    private ExportCleanup cleanup;

    @Autowired
    private FileStorage storage;

    private String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private UUID account(String handle) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, ?, ?, 'test', 'test', 0, ?, ?, 'Ada',"
                        + " 'ACTIVE', 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle);
        jdbc.update("INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, 'MEMBER', ?)", id, now);
        return id;
    }

    private String auth(UUID id) {
        return "Bearer " + new TestTokens(issuer).of(id, true, false, Role.MEMBER);
    }

    private UUID request(UUID user) throws Exception {
        var body = mvc.perform(post("/api/v1/me/exports").header("Authorization", auth(user)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1"));
    }

    private void buildAll() {
        while (builder.buildNext()) {
            // drains every requested export, also those of other tests
        }
    }

    private String statusOf(UUID exportId) {
        return jdbc.queryForObject("SELECT status FROM identity.data_exports WHERE id = ?", String.class, exportId);
    }

    private String rawToken(UUID user) {
        var link = jdbc.queryForObject(
                "SELECT payload->>'link' FROM identity.outbox_events WHERE event_type = 'identity.export.ready'"
                        + " AND payload->>'userId' = ?",
                String.class,
                user.toString());
        return link.substring(link.indexOf("#token=") + "#token=".length());
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        var entries = new LinkedHashMap<String, byte[]>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                entries.put(entry.getName(), in.readAllBytes());
            }
        }
        return entries;
    }

    private byte[] download(String token) throws Exception {
        return mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
    }

    private void downloadRefused(String token) throws Exception {
        mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void request_secondWithinADay_is409AndAfterADayIsAccepted() throws Exception {
        var user = account("ex" + suffix());
        var first = request(user);

        mvc.perform(post("/api/v1/me/exports").header("Authorization", auth(user)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EXPORT_TOO_SOON"));

        jdbc.update(
                "UPDATE identity.data_exports SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(25))),
                first);
        request(user);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.data_exports WHERE user_id = ?", Integer.class, user))
                .isEqualTo(2);
    }

    @Test
    void request_unknownAccount_is404() throws Exception {
        mvc.perform(post("/api/v1/me/exports").header("Authorization", auth(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void request_twoAtOnce_oneIsAcceptedAndOneIsTooSoon() throws Exception {
        var user = account("ex" + suffix());
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new ArrayList<Callable<Integer>>();
            for (var i = 0; i < 2; i++) {
                calls.add(() -> mvc.perform(post("/api/v1/me/exports").header("Authorization", auth(user)))
                        .andReturn()
                        .getResponse()
                        .getStatus());
            }
            var statuses = new ArrayList<Integer>();
            for (var future : pool.invokeAll(calls)) {
                statuses.add(future.get());
            }

            assertThat(statuses).containsExactlyInAnyOrder(202, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void list_returnsOnlyTheCallersOwnExportsNewestFirst() throws Exception {
        var ada = account("ex" + suffix());
        var bob = account("ex" + suffix());
        var first = request(ada);
        request(bob);
        jdbc.update(
                "UPDATE identity.data_exports SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(30))),
                first);
        var second = request(ada);

        mvc.perform(get("/api/v1/me/exports").header("Authorization", auth(ada)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second.toString()))
                .andExpect(jsonPath("$[1].id").value(first.toString()))
                .andExpect(jsonPath("$[0].fileKey").doesNotExist());
    }

    @Test
    void list_withoutToken_is401() throws Exception {
        mvc.perform(get("/api/v1/me/exports")).andExpect(status().isUnauthorized());
    }

    @Test
    void job_buildsTheZipWithFiveSectionsAndTheAvatar_andTheLinkDownloadsOnce() throws Exception {
        var user = account("ex" + suffix());
        var other = account("ot" + suffix());
        var avatar = new StorageKey("public/identity/avatars/2026/" + UUID.randomUUID() + ".png");
        storage.put(avatar, new ByteArrayInputStream("PNGBYTES".getBytes(StandardCharsets.UTF_8)), 8);
        jdbc.update("UPDATE identity.users SET avatar_key = ? WHERE id = ?", avatar.value(), user);
        jdbc.update(
                "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                user,
                HASH_MARKER,
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO identity.totp_factors (user_id, secret_encrypted, confirmed_at, created_at)"
                        + " VALUES (?, ?, ?, ?)",
                user,
                HASH_MARKER.getBytes(StandardCharsets.UTF_8),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'test', 'test', ?, 'MUTE', 'ExportSpamReason',"
                        + " ?, 'staff')",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                user,
                Timestamp.from(Instant.now().plusSeconds(3600)));
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, user_agent, ip, last_used_at, mfa_passed)"
                        + " VALUES (?, ?, ?, 'TestAgent/1.0', '203.0.113.7', ?, FALSE)",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                user,
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO identity.oauth_links (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " provider, subject, email_at_link) VALUES (?, ?, ?, 'test', 'test', ?, 'github', ?,"
                        + " 'linked-export@example.test')",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                user,
                "export-" + UUID.randomUUID());
        jdbc.update(
                "INSERT INTO identity.oauth_links (id, created_at, updated_at, created_by, updated_by, user_id,"
                        + " provider, subject, email_at_link) VALUES (?, ?, ?, 'test', 'test', ?, 'google', ?,"
                        + " 'other-link@example.test')",
                UUID.randomUUID(),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                other,
                "export-" + UUID.randomUUID());
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables,"
                        + " sensitive, priority, status, attempts, next_attempt_at, sent_at, created_at)"
                        + " VALUES (?, 'x@example.com', ?, 'ACCOUNT_VERIFY_EMAIL', NULL, TRUE, 'ACCOUNT', 'SENT', 1,"
                        + " ?, ?, ?)",
                UUID.randomUUID(),
                user,
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()));
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables,"
                        + " sensitive, priority, status, attempts, next_attempt_at, sent_at, created_at)"
                        + " VALUES (?, 'o@example.com', ?, 'OTHER_MEMBER_TEMPLATE', NULL, TRUE, 'ACCOUNT', 'SENT', 1,"
                        + " ?, ?, ?)",
                UUID.randomUUID(),
                other,
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()));
        var exportId = request(user);

        buildAll();

        assertThat(statusOf(exportId)).isEqualTo("READY");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.export.ready'"
                                + " AND sensitive AND payload->>'userId' = ?",
                        Integer.class,
                        user.toString()))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'action' = 'user.data-exported' AND payload->>'targetId' = ?",
                        Integer.class,
                        user.toString()))
                .isEqualTo(1);
        var key =
                jdbc.queryForObject("SELECT file_key FROM identity.data_exports WHERE id = ?", String.class, exportId);
        assertThat(key).startsWith("private/identity/exports/");

        var token = rawToken(user);
        var entries = unzip(download(token));

        assertThat(entries.keySet())
                .contains(
                        "identity.json",
                        "notification.json",
                        "content.json",
                        "forum.json",
                        "journal.json",
                        "files/identity/avatars/2026/"
                                + avatar.value().substring(avatar.value().lastIndexOf('/') + 1));
        var identity = new String(entries.get("identity.json"), StandardCharsets.UTF_8);
        assertThat(identity).contains(user.toString()).contains("203.0.113.7").contains("TestAgent/1.0");
        assertThat(identity)
                .contains("\"totpEnabled\" : true")
                .contains("ExportSpamReason")
                .contains("MUTE")
                .contains("\"oauthLinks\"")
                .contains("linked-export@example.test")
                .doesNotContain("other-link@example.test");
        assertThat(identity).doesNotContain(HASH_MARKER).doesNotContain(other.toString());
        var notification = new String(entries.get("notification.json"), StandardCharsets.UTF_8);
        assertThat(notification).contains("ACCOUNT_VERIFY_EMAIL").doesNotContain("OTHER_MEMBER_TEMPLATE");
        assertThat(new String(entries.get("journal.json"), StandardCharsets.UTF_8).replaceAll("\\s", ""))
                .isEqualTo(
                        "{\"accounts\":[],\"instruments\":[],\"setups\":[],\"trades\":[],\"imports\":[],"
                                + "\"plans\":[],\"settings\":null,\"images\":[],\"mistakes\":[],\"reviews\":[],\"ruleAlerts\":[],\"shares\":[],\"weeklyReviews\":[]}");
        assertThat(entries.values().stream().map(b -> new String(b, StandardCharsets.UTF_8)))
                .noneMatch(s -> s.contains(HASH_MARKER));

        downloadRefused(token);
        assertThat(statusOf(exportId)).isEqualTo("EXPIRED");

        cleanup.cleanUp();
        assertThat(storage.exists(new StorageKey(key)))
                .as("kept for the hour after the download")
                .isTrue();
        jdbc.update(
                "UPDATE identity.data_exports SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(2))),
                exportId);
        var deleted = cleanup.cleanUp();
        assertThat(deleted.files()).isGreaterThanOrEqualTo(1);
        assertThat(storage.exists(new StorageKey(key))).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT file_key FROM identity.data_exports WHERE id = ?", String.class, exportId))
                .isNull();
    }

    @Test
    void download_expiredExport_isTokenInvalid_andCleanUpExpiresItAndDeletesTheFile() throws Exception {
        var user = account("ex" + suffix());
        var exportId = request(user);
        buildAll();
        var token = rawToken(user);
        var key =
                jdbc.queryForObject("SELECT file_key FROM identity.data_exports WHERE id = ?", String.class, exportId);
        var past = Timestamp.from(Instant.now().minus(Duration.ofMinutes(5)));
        jdbc.update(
                "UPDATE identity.data_exports SET expires_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofHours(2))),
                exportId);
        jdbc.update("UPDATE identity.one_time_tokens SET expires_at = ? WHERE user_id = ?", past, user);

        downloadRefused(token);

        assertThat(statusOf(exportId)).isEqualTo("READY");
        cleanup.cleanUp();
        assertThat(statusOf(exportId)).isEqualTo("EXPIRED");
        assertThat(storage.exists(new StorageKey(key))).isFalse();
    }

    @Test
    void download_unknownToken_isTokenInvalid() throws Exception {
        downloadRefused("not-a-token-" + suffix());
    }

    @Test
    void download_blankToken_isValidationFailed() throws Exception {
        mvc.perform(post("/api/v1/public/exports/download")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void download_aTokenOfAnotherPurpose_isTokenInvalid() throws Exception {
        var user = account("ex" + suffix());
        var issued = com.edgefromzero.identity.onetimetoken.domain.OneTimeToken.issue(
                com.edgefromzero.identity.onetimetoken.domain.TokenPurpose.RESET_PASSWORD,
                user,
                "{\"exportId\":\"" + UUID.randomUUID() + "\"}",
                Instant.now(),
                Duration.ofHours(1));
        jdbc.update(
                "INSERT INTO identity.one_time_tokens (token_hash, purpose, user_id, data, expires_at, created_at)"
                        + " VALUES (?, 'RESET_PASSWORD', ?, CAST(? AS JSONB), ?, ?)",
                issued.token().tokenHash(),
                user,
                issued.token().dataJson(),
                Timestamp.from(Instant.now().plus(Duration.ofHours(1))),
                Timestamp.from(Instant.now()));

        downloadRefused(issued.raw());

        assertThat(jdbc.queryForObject(
                        "SELECT used_at FROM identity.one_time_tokens WHERE token_hash = ?",
                        Timestamp.class,
                        issued.token().tokenHash()))
                .isNull();
    }
}
