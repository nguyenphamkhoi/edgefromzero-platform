package com.edgefromzero.identity.login.infrastructure;

import com.edgefromzero.identity.account.domain.EmailAddress;
import com.edgefromzero.identity.login.application.LoginAccounts;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLoginAccounts implements LoginAccounts {

    private final JdbcTemplate jdbc;

    JdbcLoginAccounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Credentialed> findByEmail(EmailAddress email, Instant now) {
        return jdbc
                .query(
                        "SELECT u.id, c.password_hash FROM identity.users u JOIN identity.credentials c"
                                + " ON c.user_id = u.id WHERE u.email = ? AND u.status <> 'DELETED'"
                                + " AND NOT (u.status = 'DELETION_SCHEDULED' AND u.deletion_due_at <= ?)",
                        (rs, row) -> new Credentialed(rs.getObject("id", UUID.class), rs.getString("password_hash")),
                        email.value(),
                        Timestamp.from(now))
                .stream()
                .findFirst();
    }
}
