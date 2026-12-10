package com.edgefromzero.identity.deletion.infrastructure;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.attempt.domain.AttemptKeys;
import com.edgefromzero.identity.deletion.application.DeletionCancelStore;
import com.edgefromzero.identity.deletion.application.DeletionStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDeletionStore implements DeletionStore, DeletionCancelStore {

    private final JdbcTemplate jdbc;

    JdbcDeletionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LockedAccount> lockLive(UUID id) {
        return jdbc
                .query(
                        "SELECT id, email, handle, display_name, time_zone, status, deletion_due_at"
                                + " FROM identity.users WHERE id = ? AND status <> 'DELETED' FOR UPDATE",
                        (rs, row) -> new LockedAccount(
                                rs.getObject("id", UUID.class),
                                rs.getString("email"),
                                rs.getString("handle"),
                                rs.getString("display_name"),
                                rs.getString("time_zone"),
                                AccountStatus.valueOf(rs.getString("status")),
                                instant(rs.getTimestamp("deletion_due_at"))),
                        id)
                .stream()
                .findFirst();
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
    public void schedule(UUID id, Instant dueAt, Instant now) {
        jdbc.update(
                "UPDATE identity.users SET status = 'DELETION_SCHEDULED', deletion_due_at = ?, updated_at = ?,"
                        + " updated_by = ?, version = version + 1 WHERE id = ?",
                Timestamp.from(dueAt),
                Timestamp.from(now),
                id.toString(),
                id);
    }

    @Override
    public Optional<String> cancelScheduled(UUID userId, Instant now) {
        return jdbc
                .query(
                        "UPDATE identity.users SET status = CASE WHEN email_verified_at IS NOT NULL THEN 'ACTIVE'"
                                + " ELSE 'PENDING_VERIFICATION' END, deletion_due_at = NULL, updated_at = ?,"
                                + " updated_by = ?, version = version + 1"
                                + " WHERE id = ? AND status = 'DELETION_SCHEDULED' AND deletion_due_at > ?"
                                + " RETURNING handle",
                        (rs, row) -> rs.getString("handle"),
                        Timestamp.from(now),
                        userId.toString(),
                        userId,
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public boolean graceOver(UUID userId, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM identity.users WHERE id = ? AND (status = 'DELETED'"
                        + " OR (status = 'DELETION_SCHEDULED' AND deletion_due_at <= ?)))",
                Boolean.class,
                userId,
                Timestamp.from(now)));
    }

    @Override
    public Optional<Due> claimNextDue(Instant now) {
        return jdbc
                .query(
                        "SELECT id, email, avatar_key FROM identity.users u WHERE u.status = 'DELETION_SCHEDULED'"
                                + " AND u.deletion_due_at <= ? AND NOT EXISTS (SELECT 1 FROM identity.sanctions s"
                                + " WHERE s.user_id = u.id AND s.kind = 'BAN' AND s.lifted_at IS NULL"
                                + " AND (s.until IS NULL OR s.until > ?))"
                                + " ORDER BY u.deletion_due_at, u.id LIMIT 1 FOR UPDATE OF u SKIP LOCKED",
                        (rs, row) -> new Due(
                                rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("avatar_key")),
                        Timestamp.from(now),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public void anonymise(UUID id, Instant now) {
        jdbc.update(
                "UPDATE identity.users SET email = NULL, handle = NULL, display_name = 'Deleted member', bio = NULL,"
                        + " website_url = NULL, avatar_key = NULL, time_zone = NULL, email_verified_at = NULL,"
                        + " last_login_at = NULL, deletion_due_at = NULL, status = 'DELETED', updated_at = ?,"
                        + " updated_by = 'system', version = version + 1 WHERE id = ?",
                Timestamp.from(now),
                id);
    }

    @Override
    public List<String> deleteAccountRows(UUID id, String email) {
        var tickets = jdbc.queryForList(
                "SELECT token_hash FROM identity.one_time_tokens WHERE user_id = ? AND purpose = 'MFA_TICKET'",
                String.class,
                id);
        var counterKeys = new java.util.ArrayList<String>(List.of(
                AttemptKeys.resendVerificationByAccount(id),
                AttemptKeys.resetByAccount(id),
                AttemptKeys.passwordByAccount(id),
                AttemptKeys.totpByAccount(id)));
        if (email != null) {
            counterKeys.add(AttemptKeys.loginByAccount(email));
        }
        tickets.stream().map(String::trim).map(AttemptKeys::totpByTicket).forEach(counterKeys::add);
        for (var key : counterKeys) {
            jdbc.update("DELETE FROM identity.attempt_counters WHERE key = ?", key);
        }
        var exportFiles = jdbc.queryForList(
                "SELECT file_key FROM identity.data_exports WHERE user_id = ? AND file_key IS NOT NULL",
                String.class,
                id);
        jdbc.update(
                "DELETE FROM identity.refresh_tokens WHERE session_id IN"
                        + " (SELECT id FROM identity.sessions WHERE user_id = ?)",
                id);
        for (var table : List.of(
                "sessions",
                "one_time_tokens",
                "totp_factors",
                "recovery_codes",
                "sanctions",
                "data_exports",
                "credentials",
                "oauth_links",
                "user_roles")) {
            jdbc.update("DELETE FROM identity." + table + " WHERE user_id = ?", id);
        }
        return exportFiles;
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
