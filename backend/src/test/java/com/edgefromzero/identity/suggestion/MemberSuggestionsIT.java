package com.edgefromzero.identity.suggestion;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** FRM-05 against PostgreSQL (skipped without Docker): {@code GET /api/v1/public/members?prefix=}. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class MemberSuggestionsIT extends PostgresTestBase {

    private static final String URL = "/api/v1/public/members";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    /** A prefix no other test's handle starts with: 8 letters. */
    private String tag;

    @BeforeEach
    void setUp() {
        var letters = new StringBuilder("q");
        for (var c :
                UUID.randomUUID().toString().replace("-", "").substring(0, 7).toCharArray()) {
            letters.append(Character.isDigit(c) ? (char) ('g' + (c - '0')) : c);
        }
        tag = letters.toString();
    }

    private UUID account(String handle, String status, String avatarKey) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level, avatar_key) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, ?,"
                        + " ?, 0, ?)",
                id,
                now,
                now,
                handle + "@example.com",
                handle,
                "Name " + handle,
                status,
                avatarKey);
        return id;
    }

    private void ban(UUID user, Duration until) {
        var now = clock.instant();
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'BAN', 'Spam', ?, 'it')",
                UUID.randomUUID(),
                Timestamp.from(now),
                Timestamp.from(now),
                user,
                until == null ? null : Timestamp.from(now.plus(until)));
    }

    @Test
    void suggestMembers_prefixInAnyCase_returnsActiveMembersByHandleWithoutIdOrEmail() throws Exception {
        account(tag + "_bob", "ACTIVE", null);
        account(tag + "_ada", "ACTIVE", "public/identity/avatars/2026/0192abcd-ef01.png");
        account("x" + tag, "ACTIVE", null);

        mvc.perform(get(URL).param("prefix", tag.toUpperCase(java.util.Locale.ROOT)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].handle").value(tag + "_ada"))
                .andExpect(jsonPath("$[0].displayName").value("Name " + tag + "_ada"))
                .andExpect(jsonPath("$[0].avatarUrl").value("/media/identity/avatars/2026/0192abcd-ef01.png"))
                .andExpect(jsonPath("$[0].id").doesNotExist())
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[1].handle").value(tag + "_bob"))
                .andExpect(jsonPath("$[1].avatarUrl").isEmpty());
    }

    @Test
    void suggestMembers_moreThanEight_returnsTheFirstEightByHandle() throws Exception {
        for (var i = 0; i < 10; i++) {
            account(tag + i, "ACTIVE", null);
        }

        mvc.perform(get(URL).param("prefix", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].handle").value(tag + "0"))
                .andExpect(jsonPath("$[7].handle").value(tag + "7"));
    }

    @Test
    void suggestMembers_pendingBannedAndDeletedAccounts_areLeftOut() throws Exception {
        account(tag + "_live", "ACTIVE", null);
        account(tag + "_pending", "PENDING_VERIFICATION", null);
        account(tag + "_leaving", "DELETION_SCHEDULED", null);
        ban(account(tag + "_banned", "ACTIVE", null), null);
        ban(account(tag + "_tempban", "ACTIVE", null), Duration.ofDays(1));
        ban(account(tag + "_wasbanned", "ACTIVE", null), Duration.ofDays(-1));
        var gone = account(tag + "_gone", "ACTIVE", null);
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL WHERE id = ?", gone);

        mvc.perform(get(URL).param("prefix", tag))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].handle").value(tag + "_live"))
                .andExpect(jsonPath("$[1].handle").value(tag + "_wasbanned"));
    }

    @Test
    void suggestMembers_underscoreMatchesOnlyItself() throws Exception {
        account(tag + "_x", "ACTIVE", null);
        account(tag + "ax", "ACTIVE", null);

        mvc.perform(get(URL).param("prefix", tag + "_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].handle").value(tag + "_x"));
    }

    @Test
    void suggestMembers_noMatchingHandle_isAnEmptyList() throws Exception {
        mvc.perform(get(URL).param("prefix", tag + "zz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void suggestMembers_prefixTooShortTooLongOrNotAHandle_isValidationFailed() throws Exception {
        for (var prefix : new String[] {"a", "", "a".repeat(21), "ab-c", "ab%", "@ab"}) {
            mvc.perform(get(URL).param("prefix", prefix))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        mvc.perform(get(URL)).andExpect(status().isBadRequest());
    }
}
