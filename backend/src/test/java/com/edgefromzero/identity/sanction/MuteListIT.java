package com.edgefromzero.identity.sanction;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * ADM-04 slice B against PostgreSQL (skipped without Docker): the active Mutes list of the moderation workspace. Every
 * test filters with {@code q} on its own unique prefix, so it sees only the rows it created.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class MuteListIT extends PostgresTestBase {

    private static final String PATH = "/api/v1/admin/sanctions/mutes";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private record Account(UUID id, String handle) {}

    private static String prefix() {
        return "mq" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private Account account(String handle, String displayName, String status, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        var deleted = "DELETED".equals(status);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, email_verified_at, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?,"
                        + " ?, ?, ?, 0)",
                id,
                now,
                now,
                deleted ? null : handle + "@example.com",
                deleted ? null : handle,
                displayName,
                status,
                now);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return new Account(id, handle);
    }

    private Account member(String handle) {
        return account(handle, "Muted " + handle, "ACTIVE", Role.MEMBER);
    }

    private void mute(Account target, Instant until, Instant liftedAt, Account by) {
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.sanctions (id, created_at, updated_at, created_by, updated_by, user_id, kind,"
                        + " reason, until, lifted_at, lifted_by, issued_by) VALUES (?, ?, ?, 'it', 'it', ?, 'MUTE',"
                        + " 'Seeded reason', ?, ?, ?, ?)",
                UUID.randomUUID(),
                now,
                now,
                target.id(),
                Timestamp.from(until),
                liftedAt == null ? null : Timestamp.from(liftedAt),
                liftedAt == null ? null : "it",
                by.id().toString());
    }

    private String token(Account account, boolean mfa, Role... roles) {
        return "Bearer " + new TestTokens(issuer).of(account.id(), true, mfa, roles);
    }

    private Account moderator(String prefix) {
        return account(prefix + "mod", "Moderator", "ACTIVE", Role.MEMBER, Role.MODERATOR);
    }

    private ResultActions list(String token, String query) throws Exception {
        return mvc.perform(get(PATH + query).header("Authorization", token));
    }

    private static Instant in(Duration duration) {
        return Instant.now().plus(duration);
    }

    @Test
    void listActiveMutes_moderatorWithMfa_showsOnlyActiveMutesOfLiveAccountsSoonestEndFirst() throws Exception {
        var p = prefix();
        var mod = moderator(p);
        var later = member(p + "c");
        var soon = member(p + "a");
        var middle = member(p + "b");
        var lifted = member(p + "l");
        var expired = member(p + "e");
        var gone = account(p + "d", "Muted " + p + "d", "DELETED");
        mute(later, in(Duration.ofDays(3)), null, mod);
        mute(soon, in(Duration.ofHours(1)), null, mod);
        mute(middle, in(Duration.ofDays(2)), null, mod);
        mute(lifted, in(Duration.ofDays(1)), Instant.now().minusSeconds(60), mod);
        mute(expired, Instant.now().minusSeconds(3600), null, mod);
        mute(gone, in(Duration.ofDays(1)), null, mod);

        list(token(mod, true, Role.MEMBER, Role.MODERATOR), "?q=" + p)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(
                        jsonPath("$.items[*].handle").value(contains(soon.handle(), middle.handle(), later.handle())))
                .andExpect(jsonPath("$.items[0].userId").value(soon.id().toString()))
                .andExpect(jsonPath("$.items[0].displayName").value("Muted " + soon.handle()))
                .andExpect(jsonPath("$.items[0].reason").value("Seeded reason"))
                .andExpect(jsonPath("$.items[0].until").exists())
                .andExpect(jsonPath("$.items[0].issuedBy").value(mod.handle()))
                .andExpect(jsonPath("$.items[0].issuedAt").exists());
    }

    @Test
    void listActiveMutes_queryOverHandleAndDisplayName_isCaseInsensitive() throws Exception {
        var p = prefix();
        var mod = moderator(p);
        var byHandle = member(p + "x");
        var byName = account("o" + UUID.randomUUID().toString().substring(0, 8), "Name " + p, "ACTIVE", Role.MEMBER);
        var other = member(prefix());
        mute(byHandle, in(Duration.ofDays(1)), null, mod);
        mute(byName, in(Duration.ofDays(2)), null, mod);
        mute(other, in(Duration.ofDays(1)), null, mod);
        var token = token(mod, true, Role.MEMBER, Role.MODERATOR);

        list(token, "?q=" + p.toUpperCase())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].userId")
                        .value(contains(byHandle.id().toString(), byName.id().toString())));
        list(token, "?q=" + p + "x")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].userId").value(byHandle.id().toString()));
    }

    @Test
    void listActiveMutes_pagesOfTwo_splitTheRowsAndKeepTheTotal() throws Exception {
        var p = prefix();
        var mod = moderator(p);
        var first = member(p + "a");
        var second = member(p + "b");
        var third = member(p + "c");
        mute(first, in(Duration.ofHours(1)), null, mod);
        mute(second, in(Duration.ofHours(2)), null, mod);
        mute(third, in(Duration.ofHours(3)), null, mod);
        var token = token(mod, true, Role.MEMBER, Role.MODERATOR);

        list(token, "?q=" + p + "&page=0&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[*].handle").value(contains(first.handle(), second.handle())));
        list(token, "?q=" + p + "&page=1&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].handle").value(third.handle()));
    }

    @Test
    void listActiveMutes_valuesOutOfRange_are400() throws Exception {
        var token = token(moderator(prefix()), true, Role.MEMBER, Role.MODERATOR);

        for (var query : new String[] {"?size=0", "?size=101", "?page=-1", "?q=" + "x".repeat(101)}) {
            list(token, query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
        list(token, "?size=100&q=" + "x".repeat(100)).andExpect(status().isOk());
    }

    @Test
    void listActiveMutes_memberOrStaffWithoutMfa_is403() throws Exception {
        var p = prefix();
        var member = member(p + "m");
        var mod = moderator(p);

        list(token(member, true, Role.MEMBER), "")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        list(token(mod, false, Role.MEMBER, Role.MODERATOR), "")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MFA_REQUIRED"));
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }
}
