package com.edgefromzero.identity.directory.infrastructure;

import com.edgefromzero.identity.facade.MemberStats;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/** {@link MemberStats} over {@code identity.users} in one statement (ADM-03). */
@Component
class JdbcMemberStats implements MemberStats {

    private static final String COUNTS = "SELECT count(*) AS total,"
            + " count(*) FILTER (WHERE created_at >= ? AND created_at <= ?) AS new_this_week"
            + " FROM identity.users WHERE status <> 'DELETED'";

    private final JdbcTemplate jdbc;
    private final Clock clock;

    JdbcMemberStats(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @PreAuthorize("hasAuthority('DASHBOARD_VIEW')")
    public MemberCounts counts() {
        var now = clock.instant();
        return jdbc.queryForObject(
                COUNTS,
                (rs, row) -> new MemberCounts(rs.getLong("total"), rs.getLong("new_this_week")),
                Timestamp.from(now.minus(Duration.ofDays(NEW_DAYS))),
                Timestamp.from(now));
    }
}
