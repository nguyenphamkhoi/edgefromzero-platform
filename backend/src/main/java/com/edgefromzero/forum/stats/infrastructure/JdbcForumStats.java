package com.edgefromzero.forum.stats.infrastructure;

import com.edgefromzero.forum.facade.ForumStats;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/** {@link ForumStats} over {@code forum.threads} and {@code forum.replies}, one count each (ADM-03). */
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

    private long count(String sql, Timestamp from, Timestamp to) {
        var count = jdbc.queryForObject(sql, Long.class, from, to);
        return count == null ? 0 : count;
    }
}
