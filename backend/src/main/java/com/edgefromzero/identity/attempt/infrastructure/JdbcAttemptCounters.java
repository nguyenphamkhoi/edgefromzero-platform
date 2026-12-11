package com.edgefromzero.identity.attempt.infrastructure;

import com.edgefromzero.identity.attempt.application.AttemptCounterReset;
import com.edgefromzero.identity.attempt.application.AttemptCounters;
import com.edgefromzero.identity.attempt.domain.AttemptState;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAttemptCounters implements AttemptCounters, AttemptCounterReset {

    private static final String HIT = """
            INSERT INTO identity.attempt_counters AS c (key, window_start, count)
            VALUES (?, ?, 1)
            ON CONFLICT (key) DO UPDATE SET
                window_start = CASE WHEN c.window_start <= ? THEN EXCLUDED.window_start ELSE c.window_start END,
                count = CASE WHEN c.window_start <= ? THEN 1 ELSE c.count + 1 END
            RETURNING count, window_start
            """;

    private final JdbcTemplate jdbc;

    JdbcAttemptCounters(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AttemptState hit(String key, Duration window, Instant now) {
        var start = Timestamp.from(now);
        var expiredBefore = Timestamp.from(now.minus(window));
        return jdbc.queryForObject(
                HIT,
                (rs, row) -> new AttemptState(
                        rs.getInt("count"), rs.getTimestamp("window_start").toInstant()),
                key,
                start,
                expiredBefore,
                expiredBefore);
    }

    @Override
    public void clear(String key) {
        jdbc.update("DELETE FROM identity.attempt_counters WHERE key = ?", key);
    }

    @Override
    public void release(String key) {
        jdbc.update("UPDATE identity.attempt_counters SET count = GREATEST(count - 1, 0) WHERE key = ?", key);
    }
}
