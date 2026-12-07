package com.edgefromzero.identity.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.bootstrap.application.BootstrapAdministrator;
import com.edgefromzero.testsupport.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** IDN-06 bootstrap against PostgreSQL (skipped without Docker): the account, one invitation, idempotent. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class BootstrapAdministratorIT extends PostgresTestBase {

    @Autowired
    private BootstrapAdministrator bootstrap;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void run_emptyPlatform_createsTheAdministratorOnceWithOneInvitationAndAuditAndNoCredential() {
        // Other tests share the database: remove only the Administrators.
        jdbc.update("DELETE FROM identity.user_roles WHERE role = 'ADMIN'");

        assertThat(bootstrap.run("first-admin@example.com")).isTrue();
        assertThat(bootstrap.run("first-admin@example.com")).isFalse();

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.users u JOIN identity.user_roles r ON r.user_id = u.id"
                                + " WHERE u.handle = 'efz_admin' AND u.status = 'PENDING_VERIFICATION'"
                                + " AND r.role = 'ADMIN'",
                        Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.credentials c JOIN identity.users u ON u.id = c.user_id"
                                + " WHERE u.handle = 'efz_admin'",
                        Integer.class))
                .isZero();
        // Other tests write invitations and events too: count only those of this Administrator.
        var adminId = jdbc.queryForObject("SELECT id FROM identity.users WHERE handle = 'efz_admin'", String.class);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.one_time_tokens WHERE purpose = 'INVITATION'"
                                + " AND user_id = ?::uuid",
                        Integer.class,
                        adminId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.user.invited'"
                                + " AND sensitive = true AND payload ->> 'userId' = ?",
                        Integer.class,
                        adminId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM identity.outbox_events WHERE event_type = 'identity.audit.recorded'"
                                + " AND payload ->> 'action' = 'user.bootstrapped' AND payload ->> 'targetId' = ?",
                        Integer.class,
                        adminId))
                .isEqualTo(1);
    }
}
