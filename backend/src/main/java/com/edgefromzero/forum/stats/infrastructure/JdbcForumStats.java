package com.edgefromzero.forum.stats.infrastructure;

import com.edgefromzero.forum.facade.ForumStats;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/** {@link ForumStats} over {@code forum.threads}, {@code forum.replies} and {@code forum.reports}, one count each (ADM-03). */
@Component
class JdbcForumStats implements ForumStats {

    private static final String WINDOW =
            " WHERE status = 'VISIBLE' AND deleted_at IS NULL AND created_at >= ? AND created_at <= ?";

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcForumStats(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
    public ForumCounts lastSevenDays() {
        var now = clock.instant();
        var from = Timestamp.from(now.minus(Duration.ofDays(DAYS)));
        var to = Timestamp.from(now);
        return new ForumCounts(
                count("SELECT count(*) FROM forum.threads" + WINDOW, from, to),
                count("SELECT count(*) FROM forum.replies" + WINDOW, from, to));
    }

    @Override
    @PreAuthorize("hasAuthority('MODERATION_QUEUE')")
    public long openReports() {
        return count("SELECT count(*) FROM forum.reports WHERE status = 'OPEN'");
    }

    private long count(String sql, Object... args) {
        var count = jdbc.queryForObject(sql, Long.class, args);
        return count == null ? 0 : count;
    }
}
