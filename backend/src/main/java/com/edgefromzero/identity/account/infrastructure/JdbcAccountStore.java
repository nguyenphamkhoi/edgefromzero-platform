package com.edgefromzero.identity.account.infrastructure;

import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.application.AccountStore;
import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.EmailAddress;
import java.sql.Timestamp;
import java.util.Optional;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAccountStore implements AccountStore {

    static final String EMAIL_CONSTRAINT = "users_email_live_uq";
    static final String HANDLE_CONSTRAINT = "users_handle_live_uq";

    private final JdbcTemplate jdbc;

    JdbcAccountStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ExistingAccount> findLiveByEmail(EmailAddress email) {
        return jdbc
                .query(
                        "SELECT id, display_name FROM identity.users WHERE email = ? AND status <> 'DELETED'",
                        (rs, row) -> new ExistingAccount(rs.getObject("id", java.util.UUID.class), rs.getString(2)),
                        email.value())
                .stream()
                .findFirst();
    }

    @Override
    public void insert(Account account, String passwordHash) {
        var now = Timestamp.from(account.createdAt());
        var actor = account.id().toString();
        try {
            jdbc.update(
                    "INSERT INTO identity.users (id, created_at, updated_at, created_by, updated_by, version, email,"
                            + " handle, display_name, status, trust_level) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?)",
                    account.id(),
                    now,
                    now,
                    actor,
                    actor,
                    account.email().value(),
                    account.handle().value(),
                    account.displayName().value(),
                    account.status().name(),
                    account.trustLevel());
        } catch (DuplicateKeyException duplicate) {
            throw new AccountConflictException(fieldOf(duplicate), duplicate);
        }
        for (var role : account.roles()) {
            jdbc.update(
                    "INSERT INTO identity.user_roles (user_id, role, created_at) VALUES (?, ?, ?)",
                    account.id(),
                    role.name(),
                    now);
        }
        if (passwordHash != null) {
            jdbc.update(
                    "INSERT INTO identity.credentials (user_id, password_hash, changed_at) VALUES (?, ?, ?)",
                    account.id(),
                    passwordHash,
                    now);
        }
    }

    private static AccountConflictException.Field fieldOf(DuplicateKeyException duplicate) {
        var message = String.valueOf(
                NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
        if (message.contains(HANDLE_CONSTRAINT)) {
            return AccountConflictException.Field.HANDLE;
        }
        if (message.contains(EMAIL_CONSTRAINT)) {
            return AccountConflictException.Field.EMAIL;
        }
        throw duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
    }
}
