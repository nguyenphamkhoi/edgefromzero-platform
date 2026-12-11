package com.edgefromzero.identity.accountchange.infrastructure;

import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.accountchange.application.ChangeAccounts;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcChangeAccounts implements ChangeAccounts {

    static final String EMAIL_CONSTRAINT = "users_email_live_uq";
    private static final String SELECT = "SELECT u.id, u.email, u.handle, u.display_name, u.status, c.password_hash"
            + " FROM identity.users u LEFT JOIN identity.credentials c ON c.user_id = u.id"
            + " WHERE u.id = ? AND u.status <> 'DELETED'";

    private final JdbcTemplate jdbc;

    JdbcChangeAccounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Subject> findLive(UUID id) {
        return query(SELECT, id);
    }

    @Override
    public Optional<Subject> lockLive(UUID id) {
        return query(SELECT + " FOR UPDATE OF u", id);
    }

    private Optional<Subject> query(String sql, UUID id) {
        return jdbc
                .query(
                        sql,
                        (rs, row) -> new Subject(
                                rs.getObject("id", UUID.class),
                                rs.getString("email"),
                                rs.getString("handle"),
                                rs.getString("display_name"),
                                AccountStatus.valueOf(rs.getString("status")),
                                rs.getString("password_hash")),
                        id)
                .stream()
                .findFirst();
    }

    @Override
    public void replacePasswordHash(UUID id, String passwordHash, Instant now) {
        jdbc.update(
                "UPDATE identity.credentials SET password_hash = ?, changed_at = ? WHERE user_id = ?",
                passwordHash,
                Timestamp.from(now),
                id);
    }

    @Override
    public void changeEmail(UUID id, String email, AccountStatus status, Instant now) {
        var at = Timestamp.from(now);
        try {
            jdbc.update(
                    "UPDATE identity.users SET email = ?, email_verified_at = ?, status = ?, updated_at = ?,"
                            + " updated_by = ?, version = version + 1 WHERE id = ?",
                    email,
                    at,
                    status.name(),
                    at,
                    id.toString(),
                    id);
        } catch (DuplicateKeyException duplicate) {
            var message = String.valueOf(
                    NestedExceptionUtils.getMostSpecificCause(duplicate).getMessage());
            if (message.contains(EMAIL_CONSTRAINT)) {
                throw new AccountConflictException(AccountConflictException.Field.EMAIL, duplicate);
            }
            throw duplicate; // an unknown unique constraint: answered by the common handler as 409 CONFLICT
        }
    }
}
