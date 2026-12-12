package com.edgefromzero.notification.preference.infrastructure;

import com.edgefromzero.notification.preference.application.UnsubscribeTokenStore;
import com.edgefromzero.notification.preference.domain.UnsubscribeScope;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link UnsubscribeTokenStore} with plain SQL; a token is found by its hash, the primary key. */
@Repository
class JdbcUnsubscribeTokenStore implements UnsubscribeTokenStore {

    private final JdbcTemplate jdbc;

    JdbcUnsubscribeTokenStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(String tokenHash, UnsubscribeScope scope, Instant now) {
        jdbc.update(
                "INSERT INTO notification.unsubscribe_tokens (token_hash, user_id, type, subscriber_id, created_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                tokenHash,
                scope.userId(),
                scope.type(),
                scope.subscriberId(),
                Timestamp.from(now));
    }

    @Override
    public Optional<UnsubscribeScope> find(String tokenHash) {
        return jdbc
                .query(
                        "SELECT user_id, type, subscriber_id FROM notification.unsubscribe_tokens WHERE token_hash = ?",
                        (rs, n) -> new UnsubscribeScope(
                                rs.getObject("user_id", UUID.class),
                                rs.getString("type"),
                                rs.getObject("subscriber_id", UUID.class)),
                        tokenHash)
                .stream()
                .findFirst();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM notification.unsubscribe_tokens WHERE user_id = ?", userId);
    }
}
