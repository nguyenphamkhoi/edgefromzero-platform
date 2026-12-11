package com.edgefromzero.identity.emailverification.infrastructure;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.emailverification.application.VerificationAccounts;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcVerificationAccounts implements VerificationAccounts {

    private final JdbcTemplate jdbc;

    JdbcVerificationAccounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<PendingAccount> findPendingByEmail(EmailAddress email) {
        return jdbc
                .query(
                        "SELECT id, display_name FROM identity.users WHERE email = ?"
                                + " AND status = 'PENDING_VERIFICATION'",
                        (rs, row) -> new PendingAccount(rs.getObject("id", UUID.class), rs.getString("display_name")),
                        email.value())
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AccountStatus> lockLiveStatus(UUID id) {
        return jdbc
                .query(
                        "SELECT status FROM identity.users WHERE id = ? AND status <> 'DELETED' FOR UPDATE",
                        (rs, row) -> AccountStatus.valueOf(rs.getString("status")),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public void markVerified(UUID id, AccountStatus status, Instant now) {
        var at = Timestamp.from(now);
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
