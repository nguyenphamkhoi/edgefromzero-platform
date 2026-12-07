package com.edgefromzero.identity.session.infrastructure;

import com.edgefromzero.identity.session.application.RefreshTokenStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRefreshTokens implements RefreshTokenStore {

    private final JdbcTemplate jdbc;

    JdbcRefreshTokens(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TokenRow> lockByHash(String tokenHash) {
        return jdbc
                .query(
                        "SELECT t.token_hash, t.session_id, s.user_id, t.expires_at, t.used_at, s.revoked_at,"
                                + " s.mfa_passed FROM identity.refresh_tokens t"
                                + " JOIN identity.sessions s ON s.id = t.session_id"
                                + " WHERE t.token_hash = ? FOR UPDATE OF t",
                        (rs, row) -> map(rs),
                        tokenHash)
                .stream()
                .findFirst();
    }

    private static TokenRow map(ResultSet rs) throws SQLException {
        return new TokenRow(
                rs.getString("token_hash"),
                rs.getObject("session_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                instant(rs.getTimestamp("expires_at")),
                instant(rs.getTimestamp("used_at")),
                instant(rs.getTimestamp("revoked_at")),
                rs.getBoolean("mfa_passed"));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    @Override
    public void markUsed(String tokenHash, Instant usedAt, String replacedByHash) {
        jdbc.update(
                "UPDATE identity.refresh_tokens SET used_at = ?, replaced_by_hash = ? WHERE token_hash = ?",
                Timestamp.from(usedAt),
                replacedByHash,
                tokenHash);
    }

    @Override
    public void touchSession(UUID sessionId, Instant now, String ip) {
        jdbc.update(
                "UPDATE identity.sessions SET last_used_at = ?, ip = COALESCE(?, ip) WHERE id = ?",
                Timestamp.from(now),
                ip,
                sessionId);
    }

    @Override
    public void revokeSession(UUID sessionId, Instant now) {
        jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL",
                Timestamp.from(now),
                sessionId);
    }

    @Override
    public int revokeOtherSessions(UUID userId, UUID keepSessionId, Instant now) {
        return jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE user_id = ? AND id <> ? AND revoked_at IS NULL",
                Timestamp.from(now),
                userId,
                keepSessionId);
    }

    @Override
    public int revokeAllSessions(UUID userId, Instant now) {
        return jdbc.update(
                "UPDATE identity.sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL",
                Timestamp.from(now),
                userId);
    }
}
