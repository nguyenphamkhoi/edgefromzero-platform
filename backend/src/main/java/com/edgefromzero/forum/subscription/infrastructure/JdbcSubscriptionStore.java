package com.edgefromzero.forum.subscription.infrastructure;

import com.edgefromzero.forum.subscription.application.SubscriptionStore;
import com.edgefromzero.forum.subscription.domain.TargetType;
import com.edgefromzero.forum.subscription.domain.WatchLevel;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link SubscriptionStore} with plain SQL; every statement about one Member filters on their {@code user_id}. */
@Repository
class JdbcSubscriptionStore implements SubscriptionStore {

    private final JdbcTemplate jdbc;

    JdbcSubscriptionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<WatchLevel> levelOf(UUID userId, TargetType type, UUID targetId) {
        return jdbc
                .queryForList(
                        "SELECT level FROM forum.subscriptions WHERE user_id = ? AND target_type = ? AND target_id = ?",
                        String.class,
                        userId,
                        type.name(),
                        targetId)
                .stream()
                .findFirst()
                .map(WatchLevel::valueOf);
    }

    @Override
    public void save(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO forum.subscriptions (user_id, target_type, target_id, level, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT ON CONSTRAINT subscriptions_pk DO UPDATE"
                        + " SET level = EXCLUDED.level, updated_at = EXCLUDED.updated_at",
                userId,
                type.name(),
                targetId,
                level.name(),
                at,
                at);
    }

    @Override
    public boolean insertIfAbsent(UUID userId, TargetType type, UUID targetId, WatchLevel level, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "INSERT INTO forum.subscriptions (user_id, target_type, target_id, level, created_at,"
                                + " updated_at) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT ON CONSTRAINT subscriptions_pk"
                                + " DO NOTHING",
                        userId,
                        type.name(),
                        targetId,
                        level.name(),
                        at,
                        at)
                == 1;
    }

    @Override
    public boolean delete(UUID userId, TargetType type, UUID targetId) {
        return jdbc.update(
                        "DELETE FROM forum.subscriptions WHERE user_id = ? AND target_type = ? AND target_id = ?",
                        userId,
                        type.name(),
                        targetId)
                == 1;
    }

    @Override
    public Set<UUID> watchersOf(UUID threadId, UUID categoryId) {
        var watchers = new HashSet<UUID>();
        jdbc.query(
                "SELECT s.user_id FROM forum.subscriptions s WHERE s.target_type = 'THREAD' AND s.target_id = ?"
                        + " AND s.level = 'WATCHING'"
                        + " UNION"
                        + " SELECT c.user_id FROM forum.subscriptions c WHERE c.target_type = 'CATEGORY'"
                        + " AND c.target_id = ? AND c.level = 'WATCHING' AND NOT EXISTS (SELECT 1 FROM"
                        + " forum.subscriptions t WHERE t.user_id = c.user_id AND t.target_type = 'THREAD'"
                        + " AND t.target_id = ?)",
                rs -> {
                    watchers.add(rs.getObject("user_id", UUID.class));
                },
                threadId,
                categoryId,
                threadId);
        return watchers;
    }

    @Override
    public Set<UUID> mutedAmong(UUID threadId, UUID categoryId, Set<UUID> userIds) {
        var muted = new HashSet<UUID>();
        if (userIds.isEmpty()) {
            return muted;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT s.user_id FROM forum.subscriptions s WHERE s.user_id = ANY (?)"
                                    + " AND s.target_type = 'THREAD' AND s.target_id = ? AND s.level = 'MUTED'"
                                    + " UNION"
                                    + " SELECT c.user_id FROM forum.subscriptions c WHERE c.user_id = ANY (?)"
                                    + " AND c.target_type = 'CATEGORY' AND c.target_id = ? AND c.level = 'MUTED'"
                                    + " AND NOT EXISTS (SELECT 1 FROM forum.subscriptions t WHERE t.user_id ="
                                    + " c.user_id AND t.target_type = 'THREAD' AND t.target_id = ?)");
                    var ids = connection.createArrayOf("uuid", userIds.toArray());
                    statement.setArray(1, ids);
                    statement.setObject(2, threadId);
                    statement.setArray(3, ids);
                    statement.setObject(4, categoryId);
                    statement.setObject(5, threadId);
                    return statement;
                },
                rs -> {
                    muted.add(rs.getObject("user_id", UUID.class));
                });
        return muted;
    }

    @Override
    public Optional<Boolean> autoWatchOf(UUID userId) {
        return jdbc
                .queryForList("SELECT auto_watch FROM forum.member_settings WHERE user_id = ?", Boolean.class, userId)
                .stream()
                .findFirst();
    }

    @Override
    public void saveAutoWatch(UUID userId, boolean autoWatch, Instant now) {
        jdbc.update(
                "INSERT INTO forum.member_settings (user_id, auto_watch, updated_at) VALUES (?, ?, ?)"
                        + " ON CONFLICT ON CONSTRAINT member_settings_pk DO UPDATE"
                        + " SET auto_watch = EXCLUDED.auto_watch, updated_at = EXCLUDED.updated_at",
                userId,
                autoWatch,
                Timestamp.from(now));
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM forum.subscriptions WHERE user_id = ?", userId)
                + jdbc.update("DELETE FROM forum.member_settings WHERE user_id = ?", userId);
    }

    @Override
    public List<ExportedSubscription> subscriptionsOf(UUID userId) {
        return jdbc.query(
                "SELECT s.target_type, COALESCE(t.number::text, c.slug) AS target, s.level, s.updated_at"
                        + " FROM forum.subscriptions s"
                        + " LEFT JOIN forum.threads t ON s.target_type = 'THREAD' AND t.id = s.target_id"
                        + " LEFT JOIN forum.categories c ON s.target_type = 'CATEGORY' AND c.id = s.target_id"
                        + " WHERE s.user_id = ? AND COALESCE(t.number::text, c.slug) IS NOT NULL"
                        + " ORDER BY s.target_type DESC, t.number, c.slug",
                (rs, row) -> new ExportedSubscription(
                        TargetType.valueOf(rs.getString("target_type")),
                        rs.getString("target"),
                        WatchLevel.valueOf(rs.getString("level")),
                        rs.getTimestamp("updated_at").toInstant()),
                userId);
    }
}
