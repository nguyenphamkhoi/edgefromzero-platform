package com.edgefromzero.identity.session.infrastructure;

import com.edgefromzero.identity.session.application.MySessionStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMySessionStore implements MySessionStore {

    private final JdbcTemplate jdbc;

    JdbcMySessionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> findLive(UUID userId, Instant now, int limit) {
        return jdbc.query(
                "SELECT s.id, s.user_agent, s.ip, s.created_at, s.last_used_at FROM identity.sessions s"
                        + " WHERE s.user_id = ? AND s.revoked_at IS NULL"
                        + " AND EXISTS (SELECT 1 FROM identity.refresh_tokens t"
                        + " WHERE t.session_id = s.id AND t.expires_at > ?)"
                        + " ORDER BY s.last_used_at DESC, s.created_at DESC, s.id LIMIT ?",
                (rs, row) -> new Row(
                        rs.getObject("id", UUID.class),
                        rs.getString("user_agent"),
                        rs.getString("ip"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("last_used_at").toInstant()),
                userId,
                Timestamp.from(now),
                limit);
    }

    @Override
    public Optional<Revoked> revokeOwned(UUID userId, UUID sessionId, Instant now) {
        return jdbc
                .query(
                        "UPDATE identity.sessions SET revoked_at = ? WHERE id = ? AND user_id = ?"
                                + " AND revoked_at IS NULL RETURNING user_agent",
                        (rs, row) -> new Revoked(rs.getString("user_agent")),
                        Timestamp.from(now),
                        sessionId,
                        userId)
                .stream()
                .findFirst();
    }
}
