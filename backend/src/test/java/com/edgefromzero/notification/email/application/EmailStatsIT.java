package com.edgefromzero.notification.email.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.notification.facade.EmailStats;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ADM-03 slice B against PostgreSQL (skipped without Docker): {@code notification.facade.EmailStats} reads the Daily
 * cap count of the clock's UTC day (a fixed day far from the rows of other tests), the cap and the failed deliveries.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class EmailStatsIT extends PostgresTestBase {

    private static final LocalDate DAY = LocalDate.of(2099, 6, 15);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EmailDeliveries deliveries;

    @Autowired
    private EmailStats stats;

    private final List<UUID> planted = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM notification.daily_mail_count WHERE day BETWEEN ? AND ?", day(-1), day(1));
        planted.forEach(id -> jdbc.update("DELETE FROM notification.email_deliveries WHERE id = ?", id));
    }

    private static Date day(int offset) {
        return Date.valueOf(DAY.plusDays(offset));
    }

    private void delivery(String status) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO notification.email_deliveries (id, to_address, user_id, template_code, sensitive, priority,"
                        + " status, attempts, next_attempt_at, created_at) VALUES (?, 'stats@example.com', NULL,"
                        + " 'forum-reply', FALSE, 'NOTIFICATION', ?, 5, ?, ?)",
                id,
                status,
                now,
                now);
        planted.add(id);
    }

    private EmailStats.EmailCounts countsAt(Instant now) {
        return new ReadEmailStats(deliveries, Clock.fixed(now, ZoneOffset.UTC), 90).counts();
    }

    @Test
    void counts_noRowForTheDay_sentTodayIsZero() {
        assertThat(countsAt(DAY.atTime(12, 0).toInstant(ZoneOffset.UTC)).sentToday())
                .isZero();
    }

    @Test
    void counts_rowsAroundTheUtcDay_readsOnlyTheClocksDay() {
        jdbc.update(
                "INSERT INTO notification.daily_mail_count (day, sent) VALUES (?, 3), (?, 42), (?, 5)",
                day(-1),
                day(0),
                day(1));

        assertThat(countsAt(DAY.atStartOfDay().toInstant(ZoneOffset.UTC)).sentToday())
                .isEqualTo(42);
        assertThat(countsAt(DAY.plusDays(1)
                                .atStartOfDay()
                                .toInstant(ZoneOffset.UTC)
                                .minusMillis(1))
                        .sentToday())
                .isEqualTo(42);
        assertThat(countsAt(DAY.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC))
                        .sentToday())
                .isEqualTo(5);
        assertThat(countsAt(DAY.atStartOfDay().toInstant(ZoneOffset.UTC)).dailyLimit())
                .isEqualTo(90);
    }

    @Test
    void counts_plantedDeliveries_countsOnlyFailedOnes() {
        var now = DAY.atTime(12, 0).toInstant(ZoneOffset.UTC);
        var before = countsAt(now).failed();
        delivery("FAILED");
        delivery("FAILED");
        delivery("PENDING");
        delivery("DISCARDED");
        delivery("SENT");

        assertThat(countsAt(now).failed()).isEqualTo(before + 2);
    }

    @Test
    void counts_withEmailHealth_answersThroughTheFacadeBeanWithTheConfiguredCap() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("admin", null, "EMAIL_HEALTH"));
        var before = stats.counts();
        delivery("FAILED");

        var after = stats.counts();

        assertThat(after.failed()).isEqualTo(before.failed() + 1);
        assertThat(after.dailyLimit()).isPositive();
    }

    @Test
    void counts_withDashboardViewOnly_isDenied() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("author", null, "DASHBOARD_VIEW"));

        assertThatThrownBy(() -> stats.counts()).isInstanceOf(AccessDeniedException.class);
    }
}
