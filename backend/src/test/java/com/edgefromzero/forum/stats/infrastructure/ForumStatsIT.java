package com.edgefromzero.forum.stats.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edgefromzero.forum.facade.ForumStats;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ADM-03 slice B against PostgreSQL (skipped without Docker): {@code forum.facade.ForumStats} counts the planted
 * Threads and Replies, with the 7-day boundary taken from a fixed clock far from the rows of other tests, and the open
 * Reports.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
class ForumStatsIT extends PostgresTestBase {

    private static final Instant NOW = Instant.parse("2099-06-15T12:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ForumStats stats;

    private UUID categoryId;
    private final List<UUID> threads = new ArrayList<>();
    private final List<UUID> reports = new ArrayList<>();

    @BeforeEach
    void setUp() {
        categoryId = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                "INSERT INTO forum.categories (id, created_at, updated_at, created_by, updated_by, version, slug, name,"
                        + " position, colour, who_can_start, qa_mode) VALUES (?, ?, ?, 'it', 'it', 0, ?, 'Stats tests',"
                        + " 0, '#aabbcc', 'EVERYONE', FALSE)",
                categoryId,
                now,
                now,
                "stats-" + UUID.randomUUID().toString().substring(0, 8));
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        reports.forEach(id -> jdbc.update("DELETE FROM forum.reports WHERE id = ?", id));
        threads.forEach(id -> {
            jdbc.update("DELETE FROM forum.replies WHERE thread_id = ?", id);
            jdbc.update("DELETE FROM forum.threads WHERE id = ?", id);
        });
        jdbc.update("DELETE FROM forum.categories WHERE id = ?", categoryId);
    }

    private UUID thread(Instant createdAt, String status, boolean deleted) {
        var id = UUID.randomUUID();
        var at = Timestamp.from(createdAt);
        jdbc.update(
                "INSERT INTO forum.threads (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " number, slug, category_id, author_id, title, first_body_html, first_body_text, status,"
                        + " last_reply_at) VALUES (?, ?, ?, 'it', 'it', 0, ?, nextval('forum.thread_number_seq'),"
                        + " 'stats-thread', ?, ?, 'A thread for the stats', '<p>body</p>', 'body', ?, ?)",
                id,
                at,
                at,
                deleted ? at : null,
                categoryId,
                UUID.randomUUID(),
                status,
                at);
        threads.add(id);
        return id;
    }

    private void reply(UUID threadId, int number, Instant createdAt, String status, boolean deleted) {
        var at = Timestamp.from(createdAt);
        jdbc.update(
                "INSERT INTO forum.replies (id, created_at, updated_at, created_by, updated_by, version, deleted_at,"
                        + " thread_id, number, author_id, body_html, body_text, status) VALUES (?, ?, ?, 'it', 'it', 0,"
                        + " ?, ?, ?, ?, '<p>r</p>', 'r', ?)",
                UUID.randomUUID(),
                at,
                at,
                deleted ? at : null,
                threadId,
                number,
                UUID.randomUUID(),
                status);
    }

    private void report(String status) {
        var id = UUID.randomUUID();
        var at = Timestamp.from(Instant.now());
        var open = status.equals("OPEN");
        jdbc.update(
                "INSERT INTO forum.reports (id, created_at, updated_at, created_by, updated_by, target_type, target_id,"
                        + " reporter_id, reason, status, decided_by, decided_at, decision) VALUES (?, ?, ?, 'it', 'it',"
                        + " 'MEMBER', ?, ?, 'SPAM', ?, ?, ?, ?)",
                id,
                at,
                at,
                UUID.randomUUID(),
                UUID.randomUUID(),
                status,
                open ? null : UUID.randomUUID(),
                open ? null : at,
                open ? null : "DISMISS");
        reports.add(id);
    }

    private ForumStats.ForumCounts countsAt(Instant now) {
        return new JdbcForumStats(jdbc, Clock.fixed(now, ZoneOffset.UTC)).lastSevenDays();
    }

    @Test
    void lastSevenDays_rowsAroundTheBoundary_countsVisibleNotDeletedOnesInTheWindow() {
        var before = countsAt(NOW);
        var boundary = NOW.minus(Duration.ofDays(7));
        var inside = thread(boundary, "VISIBLE", false);
        thread(NOW, "VISIBLE", false);
        thread(boundary.minusSeconds(1), "VISIBLE", false);
        thread(NOW.plusSeconds(1), "VISIBLE", false);
        thread(NOW.minus(Duration.ofDays(1)), "HIDDEN", false);
        thread(NOW.minus(Duration.ofDays(1)), "PENDING_APPROVAL", false);
        thread(NOW.minus(Duration.ofDays(1)), "VISIBLE", true);
        reply(inside, 1, boundary, "VISIBLE", false);
        reply(inside, 2, NOW, "VISIBLE", false);
        reply(inside, 3, boundary.minusSeconds(1), "VISIBLE", false);
        reply(inside, 4, NOW.plusSeconds(1), "VISIBLE", false);
        reply(inside, 5, NOW.minus(Duration.ofDays(1)), "HIDDEN", false);
        reply(inside, 6, NOW.minus(Duration.ofDays(1)), "VISIBLE", true);

        var after = countsAt(NOW);

        assertThat(after.threads()).isEqualTo(before.threads() + 2);
        assertThat(after.replies()).isEqualTo(before.replies() + 2);
    }

    @Test
    void lastSevenDays_withDashboardView_answersThroughTheFacadeBean() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("staff", null, "DASHBOARD_VIEW"));
        var before = stats.lastSevenDays();
        var id = thread(Instant.now().minus(Duration.ofHours(1)), "VISIBLE", false);
        reply(id, 1, Instant.now().minus(Duration.ofMinutes(30)), "VISIBLE", false);

        var after = stats.lastSevenDays();

        assertThat(after.threads()).isEqualTo(before.threads() + 1);
        assertThat(after.replies()).isEqualTo(before.replies() + 1);
    }

    @Test
    void lastSevenDays_withoutDashboardView_isDenied() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("member", null, "FORUM_PARTICIPATE"));

        assertThatThrownBy(() -> stats.lastSevenDays()).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void openReports_withModerationQueue_countsOnlyOpenReports() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("moderator", null, "MODERATION_QUEUE"));
        var before = stats.openReports();
        report("OPEN");
        report("OPEN");
        report("UPHELD");
        report("DISMISSED");

        var after = stats.openReports();

        assertThat(after).isEqualTo(before + 2);
    }

    @Test
    void openReports_withDashboardViewOnly_isDenied() {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken("author", null, "DASHBOARD_VIEW"));

        assertThatThrownBy(() -> stats.openReports()).isInstanceOf(AccessDeniedException.class);
    }
}
