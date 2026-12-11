package com.edgefromzero.notification.facade;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** IDN-12 slice B1 against PostgreSQL (skipped without Docker): the member's deliveries and nobody else's. */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class NotificationDataExporterIT extends PostgresTestBase {

    @Autowired
    private NotificationDataExporter exporter;

    @Autowired
    private JdbcTemplate jdbc;

    private void delivery(UUID userId, String template, String variables) {
        var at = Timestamp.from(Instant.parse("2026-12-10T10:00:00Z"));
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, variables,"
                        + " sensitive, priority, status, attempts, next_attempt_at, sent_at, created_at)"
                        + " VALUES (?, 'a@example.com', ?, ?, CAST(? AS JSONB), FALSE, 'ACCOUNT', 'SENT', 1, ?, ?, ?)",
                UUID.randomUUID(),
                userId,
                template,
                variables,
                at,
                at,
                at);
    }

    @Test
    void export_member_listsTheirDeliveriesWithoutVariablesOrAddresses() {
        var ada = UUID.randomUUID();
        var bob = UUID.randomUUID();
        delivery(ada, "ACCOUNT_VERIFY_EMAIL", "{\"link\":\"https://x/secret-link\"}");
        delivery(bob, "ACCOUNT_RESET_PASSWORD", null);

        var part = exporter.export(ada);

        assertThat(exporter.section()).isEqualTo("notification");
        assertThat(part.data().toString())
                .contains("ACCOUNT_VERIFY_EMAIL")
                .contains("SENT")
                .doesNotContain("secret-link")
                .doesNotContain("a@example.com")
                .doesNotContain("ACCOUNT_RESET_PASSWORD");
        assertThat(part.files()).isEmpty();
    }

    @Test
    void export_memberWithoutDeliveries_hasAnEmptyList() {
        assertThat(exporter.export(UUID.randomUUID()).data().toString()).contains("emailDeliveries=[]");
    }
}
