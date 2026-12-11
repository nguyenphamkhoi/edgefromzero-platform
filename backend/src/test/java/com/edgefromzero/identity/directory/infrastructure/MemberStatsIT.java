package com.edgefromzero.identity.directory.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.identity.facade.MemberStats;
import com.edgefromzero.testsupport.PostgresTestBase;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
 * ADM-03 slice B against PostgreSQL (skipped without Docker): {@code identity.facade.MemberStats} counts the planted
 * accounts, with the 7-day boundary taken from a fixed clock far from the rows of other tests.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class MemberStatsIT extends PostgresTestBase {

    private static final Instant NOW = Instant.parse("2099-06-15T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MemberStats stats;

    private final List<UUID> planted = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        planted.forEach(id -> jdbc.update("DELETE FROM identity.users WHERE id = ?", id));
    }

    private void account(Instant createdAt, String status) {
        var id = UUID.randomUUID();
        var handle = "mst" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        var deleted = "DELETED".equals(status);
        jdbc.update(
                "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email, handle,"
                        + " display_name, status, trust_level) VALUES (?, ?, ?, 'it', 'it', 0, ?, ?, 'Stats', ?, 0)",
                id,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt),
                deleted ? null : handle + "@example.com",
                deleted ? null : handle,
                status);
        planted.add(id);
    }

    private MemberStats.MemberCounts countsAt(Instant now) {
        return new JdbcMemberStats(jdbc, Clock.fixed(now, ZoneOffset.UTC)).counts();
    }

    @Test
    void counts_accountsAroundTheSevenDayBoundary_countsLiveOnesAndNewOnesInTheWindow() {
        var before = countsAt(NOW);
        var boundary = NOW.minus(Duration.ofDays(7));
        account(boundary, "ACTIVE");
        account(NOW, "PENDING_VERIFICATION");
        account(boundary.minusSeconds(1), "ACTIVE");
        account(NOW.plusSeconds(1), "DELETION_SCHEDULED");
        account(NOW.minus(Duration.ofDays(1)), "DELETED");

        var after = countsAt(NOW);

        assertThat(after.total()).isEqualTo(before.total() + 4);
        assertThat(after.newThisWeek()).isEqualTo(before.newThisWeek() + 2);
    }

    @Test
    void counts_withDashboardView_answersThroughTheFacadeBean() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("staff", null, "DASHBOARD_VIEW"));
        var before = stats.counts();
        account(Instant.now().minus(Duration.ofDays(30)), "ACTIVE");

        assertThat(stats.counts().total()).isEqualTo(before.total() + 1);
    }

    @Test
    void counts_withoutDashboardView_isDenied() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("member", null, "FORUM_PARTICIPATE"));

        assertThatThrownBy(() -> stats.counts()).isInstanceOf(AccessDeniedException.class);
    }
}
