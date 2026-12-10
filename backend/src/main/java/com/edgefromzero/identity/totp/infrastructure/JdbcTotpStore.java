package com.edgefromzero.identity.totp.infrastructure;

import com.edgefromzero.identity.totp.application.TotpStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTotpStore implements TotpStore {

    private final JdbcTemplate jdbc;

    JdbcTotpStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Member> findMember(UUID userId) {
        return jdbc
                .query(
                        "SELECT u.id, u.handle, EXISTS (SELECT 1 FROM identity.user_roles r WHERE r.user_id = u.id"
                                + " AND r.role IN ('ADMIN', 'MODERATOR', 'AUTHOR')) AS staff"
                                + " FROM identity.users u WHERE u.id = ? AND u.status <> 'DELETED'",
                        (rs, row) -> new Member(
                                rs.getObject("id", UUID.class), rs.getString("handle"), rs.getBoolean("staff")),
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Factor> findFactor(UUID userId) {
        return jdbc
                .query(
                        "SELECT secret_encrypted, confirmed_at FROM identity.totp_factors WHERE user_id = ?",
                        (rs, row) -> {
                            var confirmed = rs.getTimestamp("confirmed_at");
                            return new Factor(
                                    rs.getBytes("secret_encrypted"), confirmed == null ? null : confirmed.toInstant());
                        },
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean isEnabled(UUID userId) {
        return jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.totp_factors WHERE user_id = ? AND confirmed_at IS NOT NULL)",
                Boolean.class,
                userId);
    }

    @Override
    public boolean replacePending(UUID userId, byte[] secretEncrypted, Instant now) {
        return jdbc.update(
                        "INSERT INTO identity.totp_factors AS f (user_id, secret_encrypted, created_at) VALUES (?, ?, ?)"
                                + " ON CONFLICT (user_id) DO UPDATE SET secret_encrypted = EXCLUDED.secret_encrypted,"
                                + " created_at = EXCLUDED.created_at, last_used_step = NULL WHERE f.confirmed_at IS NULL",
                        userId,
                        secretEncrypted,
                        Timestamp.from(now))
                > 0;
    }

    @Override
    public boolean confirm(UUID userId, long step, Instant now) {
        return jdbc.update(
                        "UPDATE identity.totp_factors SET confirmed_at = ?, last_used_step = ?"
                                + " WHERE user_id = ? AND confirmed_at IS NULL",
                        Timestamp.from(now),
                        step,
                        userId)
                > 0;
    }

    @Override
    public boolean useStep(UUID userId, long step) {
        return jdbc.update(
                        "UPDATE identity.totp_factors SET last_used_step = ? WHERE user_id = ?"
                                + " AND confirmed_at IS NOT NULL AND (last_used_step IS NULL OR last_used_step < ?)",
                        step,
                        userId,
                        step)
                > 0;
    }

    @Override
    public void delete(UUID userId) {
        jdbc.update("DELETE FROM identity.recovery_codes WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM identity.totp_factors WHERE user_id = ?", userId);
    }

    @Override
    public void replaceRecoveryCodes(UUID userId, List<String> hashes, Instant now) {
        jdbc.update("DELETE FROM identity.recovery_codes WHERE user_id = ?", userId);
        for (var hash : hashes) {
            jdbc.update(
                    "INSERT INTO identity.recovery_codes (user_id, code_hash, created_at) VALUES (?, ?, ?)",
                    userId,
                    hash,
                    Timestamp.from(now));
        }
    }

    @Override
    public List<String> unusedRecoveryHashes(UUID userId) {
        return jdbc.queryForList(
                "SELECT code_hash FROM identity.recovery_codes WHERE user_id = ? AND used_at IS NULL",
                String.class,
                userId);
    }

    @Override
    public boolean markRecoveryUsed(UUID userId, String hash, Instant now) {
        return jdbc.update(
                        "UPDATE identity.recovery_codes SET used_at = ? WHERE user_id = ? AND code_hash = ? AND used_at IS NULL",
                        Timestamp.from(now),
                        userId,
                        hash)
                > 0;
    }

    @Override
    public int unusedRecoveryCount(UUID userId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM identity.recovery_codes WHERE user_id = ? AND used_at IS NULL",
                Integer.class,
                userId);
    }

    @Override
    public Optional<Instant> liveSessionCreatedAt(UUID userId, UUID sessionId) {
        return jdbc
                .query(
                        "SELECT created_at FROM identity.sessions WHERE id = ? AND user_id = ? AND revoked_at IS NULL",
                        (rs, row) -> rs.getTimestamp("created_at").toInstant(),
                        sessionId,
                        userId)
                .stream()
                .findFirst();
    }

    @Override
    public boolean markSessionMfaPassed(UUID sessionId, UUID userId) {
        return jdbc.update(
                        "UPDATE identity.sessions SET mfa_passed = TRUE WHERE id = ? AND user_id = ? AND revoked_at IS NULL",
                        sessionId,
                        userId)
                > 0;
    }
}
