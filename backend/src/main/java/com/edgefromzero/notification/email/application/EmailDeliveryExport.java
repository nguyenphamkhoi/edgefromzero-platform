package com.edgefromzero.notification.email.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The notification part of a member's data export (IDN-12): the email deliveries of {@code user_id} with template,
 * status and dates. Never the variables, so no link or token leaves with the export; not the address either (the
 * identity section has it).
 */
@Component
public class EmailDeliveryExport {

    /** One delivery. */
    public record Delivery(String template, String status, Instant createdAt, Instant sentAt) {}

    private final JdbcTemplate jdbc;

    EmailDeliveryExport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Delivery> deliveriesOf(UUID userId) {
        return jdbc.query(
                "SELECT template_code, status, created_at, sent_at FROM notification.email_deliveries"
                        + " WHERE user_id = ? ORDER BY created_at, id",
                (rs, n) -> new Delivery(
                        rs.getString("template_code"),
                        rs.getString("status"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("sent_at") == null
                                ? null
                                : rs.getTimestamp("sent_at").toInstant()),
                userId);
    }
}
