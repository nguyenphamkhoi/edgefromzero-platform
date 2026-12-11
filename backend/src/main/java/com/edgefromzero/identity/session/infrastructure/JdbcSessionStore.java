package com.edgefromzero.identity.session.infrastructure;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.session.application.SessionStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSessionStore implements SessionStore {

    private final JdbcTemplate jdbc;

    JdbcSessionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Subject> findSubject(UUID userId) {
        var user = jdbc
                .query(
                        "SELECT handle, display_name, email_verified_at IS NOT NULL AS verified FROM identity.users"
                                + " WHERE id = ? AND status <> 'DELETED'",
                        (rs, row) -> new UserRow(
                                rs.getString("handle"), rs.getString("display_name"), rs.getBoolean("verified")),
                        userId)
                .stream()
                .findFirst();
        if (user.isEmpty()) {
            return Optional.empty();
        }
        var roles = EnumSet.noneOf(Role.class);
        jdbc.query(
                "SELECT role FROM identity.user_roles WHERE user_id = ?",
                rs -> {
                    roles.add(Role.valueOf(rs.getString("role")));
                },
                userId);
        var row = user.get();
        return Optional.of(new Subject(row.handle(), row.displayName(), roles, row.verified()));
    }

    @Override
    public void insertSession(UUID id, UUID userId, String userAgent, String ip, boolean mfaPassed, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO identity.sessions (id, created_at, user_id, user_agent, ip, last_used_at, mfa_passed)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                id,
                at,
                userId,
                userAgent,
                ip,
                at,
                mfaPassed);
    }

    @Override
    public void insertRefreshToken(String tokenHash, UUID sessionId, Instant issuedAt, Instant expiresAt) {
        jdbc.update(
                "INSERT INTO identity.refresh_tokens (token_hash, session_id, issued_at, expires_at)"
                        + " VALUES (?, ?, ?, ?)",
                tokenHash,
                sessionId,
                Timestamp.from(issuedAt),
                Timestamp.from(expiresAt));
    }

    @Override
    public void markLogin(UUID userId, Instant now) {
        jdbc.update("UPDATE identity.users SET last_login_at = ? WHERE id = ?", Timestamp.from(now), userId);
    }

    private record UserRow(String handle, String displayName, boolean verified) {}
}
