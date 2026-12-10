package com.edgefromzero.identity.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** IDN-10 against PostgreSQL (skipped without Docker): rows, outbox events in the transaction, the last-admin race. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
class RoleChangeIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AccessTokenIssuer issuer;

    private UUID account(String handle, Role... roles) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, ?, ?, 'test', 'test', 0, ?, ?, 'Test',"
                        + " 'ACTIVE', 0)",
                id,
                now,
                now,
                handle + "@example.com",
                handle);
        for (var role : roles) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    id,
                    role.name(),
                    now);
        }
        return id;
    }

    private String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private int status(UUID actor, UUID target, String body) throws Exception {
        var token = new TestTokens(issuer).of(actor, true, true, Role.MEMBER, Role.ADMIN);
        return mvc.perform(put("/api/v1/admin/users/" + target + "/roles")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    void setRoles_grant_storesRolesAndWritesEventAndAuditInTheOutbox() throws Exception {
        var admin = account("adm" + suffix(), Role.MEMBER, Role.ADMIN);
        var target = account("tgt" + suffix(), Role.MEMBER);

        assertThat(status(admin, target, "{\"roles\":[\"MODERATOR\"]}")).isEqualTo(200);

        assertThat(jdbc.queryForList("SELECT role FROM identity.user_roles WHERE user_id = ?", String.class, target))
                .containsExactlyInAnyOrder("MEMBER", "MODERATOR");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.changed'"
                                + " AND payload->>'userId' = ?",
                        Integer.class,
                        target.toString()))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload->>'targetId' = ? AND payload->>'action' = 'user.roles-changed'",
                        Integer.class,
                        target.toString()))
                .isEqualTo(1);
    }

    @Test
    void setRoles_unchanged_writesNoEvent() throws Exception {
        var admin = account("adm" + suffix(), Role.MEMBER, Role.ADMIN);
        var target = account("tgt" + suffix(), Role.MEMBER);

        assertThat(status(admin, target, "{\"roles\":[]}")).isEqualTo(200);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE payload->>'userId' = ?"
                                + " OR payload->>'targetId' = ?",
                        Integer.class,
                        target.toString(),
                        target.toString()))
                .isZero();
    }

    @Test
    void setRoles_theOtherAdministratorIsScheduledForDeletion_theLastLiveOneKeepsTheRole() throws Exception {
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL"
                + " WHERE id IN (SELECT user_id FROM identity.user_roles WHERE role = 'ADMIN')");
        var live = account("adl" + suffix(), Role.MEMBER, Role.ADMIN);
        var leaving = account("adx" + suffix(), Role.MEMBER, Role.ADMIN);
        jdbc.update(
                "UPDATE identity.users SET status = 'DELETION_SCHEDULED', deletion_due_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().plusSeconds(3600)),
                leaving);

        assertThat(status(live, live, "{\"roles\":[\"MEMBER\"]}")).isEqualTo(409);

        assertThat(jdbc.queryForList("SELECT role FROM identity.user_roles WHERE user_id = ?", String.class, live))
                .contains("ADMIN");
    }

    @Test
    void setRoles_twoAdministratorsRemoveEachOtherAtOnce_exactlyOneSucceeds() throws Exception {
        // Other tests leave Administrators behind: make the two below the only live ones for this check.
        jdbc.update("UPDATE identity.users SET status = 'DELETED', email = NULL, handle = NULL"
                + " WHERE id IN (SELECT user_id FROM identity.user_roles WHERE role = 'ADMIN')");
        var a = account("ada" + suffix(), Role.MEMBER, Role.ADMIN);
        var b = account("adb" + suffix(), Role.MEMBER, Role.ADMIN);
        var body = "{\"roles\":[\"MEMBER\"]}";
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                start.await();
                return status(a, b, body);
            });
            var second = pool.submit(() -> {
                start.await();
                return status(b, a, body);
            });
            start.countDown();
            var statuses = new ArrayList<>(java.util.List.of(first.get(), second.get()));
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.user_roles r JOIN identity.users u ON u.id = r.user_id"
                                + " WHERE r.role = 'ADMIN' AND u.status <> 'DELETED'",
                        Integer.class))
                .isEqualTo(1);
    }
}
