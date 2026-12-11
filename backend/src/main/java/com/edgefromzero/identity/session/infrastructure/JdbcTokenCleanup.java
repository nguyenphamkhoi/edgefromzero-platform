package com.edgefromzero.identity.session.infrastructure;

import com.edgefromzero.identity.session.application.TokenCleanupStore;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** One short transaction per batch, so the job never holds a long lock. */
@Repository
class JdbcTokenCleanup implements TokenCleanupStore {

    private static final String STALE = "SELECT id FROM identity.sessions WHERE revoked_at < ? OR last_used_at < ?";

    private final JdbcTemplate jdbc;

    JdbcTokenCleanup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public int deleteRefreshTokensExpiredBefore(Instant cutoff, int batch) {
        return jdbc.update(
                "DELETE FROM identity.refresh_tokens WHERE token_hash IN"
                        + " (SELECT token_hash FROM identity.refresh_tokens WHERE expires_at < ? LIMIT ?)",
                Timestamp.from(cutoff),
                batch);
    }

    @Override
    @Transactional
    public int deleteRefreshTokensOfStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch) {
        return jdbc.update(
                "DELETE FROM identity.refresh_tokens WHERE token_hash IN"
                        + " (SELECT token_hash FROM identity.refresh_tokens WHERE session_id IN (" + STALE
                        + ") LIMIT ?)",
                Timestamp.from(revokedBefore),
                Timestamp.from(unusedBefore),
                batch);
    }

    @Override
    @Transactional
    public int deleteStaleSessions(Instant revokedBefore, Instant unusedBefore, int batch) {
        return jdbc.update(
                "DELETE FROM identity.sessions WHERE id IN"
                        + " (SELECT s.id FROM identity.sessions s WHERE (s.revoked_at < ? OR s.last_used_at < ?)"
                        + " AND NOT EXISTS (SELECT 1 FROM identity.refresh_tokens t WHERE t.session_id = s.id)"
                        + " LIMIT ?)",
                Timestamp.from(revokedBefore),
                Timestamp.from(unusedBefore),
                batch);
    }

    @Override
    @Transactional
    public int deleteOneTimeTokensExpiredBefore(Instant cutoff, int batch) {
        return jdbc.update(
                "DELETE FROM identity.one_time_tokens WHERE token_hash IN"
                        + " (SELECT token_hash FROM identity.one_time_tokens WHERE expires_at < ? LIMIT ?)",
                Timestamp.from(cutoff),
                batch);
    }

    @Override
    @Transactional
    public int deleteAttemptCountersStartedBefore(Instant cutoff, int batch) {
        return jdbc.update(
                "DELETE FROM identity.attempt_counters WHERE key IN"
                        + " (SELECT key FROM identity.attempt_counters WHERE window_start < ? LIMIT ?)",
                Timestamp.from(cutoff),
                batch);
    }
}
