package com.edgefromzero.notification.digest.infrastructure;

import com.edgefromzero.notification.digest.application.DigestStore;
import com.edgefromzero.notification.digest.domain.DigestFrequency;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link DigestStore} with plain SQL; every read filters on the primary key's {@code user_id}. */
@Repository
class JdbcDigestStore implements DigestStore {

    private final JdbcTemplate jdbc;

    JdbcDigestStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DigestFrequency> frequencyOf(UUID userId) {
        return jdbc
                .queryForList(
                        "SELECT frequency FROM notification.digest_settings WHERE user_id = ?", String.class, userId)
                .stream()
                .findFirst()
                .map(DigestFrequency::valueOf);
    }

    @Override
    public void upsert(UUID userId, DigestFrequency frequency, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO notification.digest_settings (user_id, frequency, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?) ON CONFLICT (user_id) DO UPDATE SET frequency = EXCLUDED.frequency,"
                        + " updated_at = EXCLUDED.updated_at",
                userId,
                frequency.name(),
                at,
                at);
    }

    @Override
    public List<UUID> dailyAfter(UUID afterId, int limit) {
        return afterId == null
                ? jdbc.queryForList(
                        "SELECT user_id FROM notification.digest_settings WHERE frequency = 'DAILY'"
                                + " ORDER BY user_id LIMIT ?",
                        UUID.class,
                        limit)
                : jdbc.queryForList(
                        "SELECT user_id FROM notification.digest_settings WHERE frequency = 'DAILY' AND user_id > ?"
                                + " ORDER BY user_id LIMIT ?",
                        UUID.class,
                        afterId,
                        limit);
    }

    @Override
    public Set<UUID> dailyAmong(Collection<UUID> userIds) {
        var found = new HashSet<UUID>();
        if (userIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT user_id FROM notification.digest_settings"
                            + " WHERE user_id = ANY (?) AND frequency = 'DAILY'");
                    statement.setArray(1, connection.createArrayOf("uuid", userIds.toArray()));
                    return statement;
                },
                rs -> {
                    found.add(rs.getObject("user_id", UUID.class));
                });
        return found;
    }

    @Override
    public boolean insertRun(UUID userId, DigestFrequency period, LocalDate periodStart, Instant now) {
        return jdbc.update(
                        "INSERT INTO notification.digest_runs (user_id, period, period_start, created_at)"
                                + " VALUES (?, ?, ?, ?) ON CONFLICT ON CONSTRAINT digest_runs_pk DO NOTHING",
                        userId,
                        period.name(),
                        Date.valueOf(periodStart),
                        Timestamp.from(now))
                == 1;
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM notification.digest_settings WHERE user_id = ?", userId)
                + jdbc.update("DELETE FROM notification.digest_runs WHERE user_id = ?", userId);
    }
}
