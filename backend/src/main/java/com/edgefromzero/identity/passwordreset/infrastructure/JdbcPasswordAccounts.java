package com.edgefromzero.identity.passwordreset.infrastructure;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.passwordreset.application.PasswordAccounts;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPasswordAccounts implements PasswordAccounts {

    private final JdbcTemplate jdbc;

    JdbcPasswordAccounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LiveAccount> lockLive(UUID id) {
        return jdbc
                .query(
                        "SELECT id, email, handle, status FROM identity.users WHERE id = ? AND status <> 'DELETED'"
                                + " FOR UPDATE",
                        (rs, row) -> new LiveAccount(
                                rs.getObject("id", UUID.class),
                                rs.getString("email"),
                                rs.getString("handle"),
                                AccountStatus.valueOf(rs.getString("status"))),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public void setPassword(UUID id, String passwordHash, AccountStatus status, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT (user_id) DO UPDATE SET password_hash = EXCLUDED.password_hash,"
                        + " changed_at = EXCLUDED.changed_at",
                id,
                passwordHash,
                at);
        jdbc.update(
                "UPDATE identity.users SET status = ?, email_verified_at = COALESCE(email_verified_at, ?),"
                        + " updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                status.name(),
                at,
                at,
                id.toString(),
                id);
    }
}
