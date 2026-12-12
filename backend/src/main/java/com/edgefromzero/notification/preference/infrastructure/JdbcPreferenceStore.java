package com.edgefromzero.notification.preference.infrastructure;

import com.edgefromzero.notification.preference.application.PreferenceStore;
import com.edgefromzero.notification.preference.domain.Channel;
import com.edgefromzero.notification.preference.domain.PreferenceType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@link PreferenceStore} with plain SQL; every read filters on the primary key's {@code user_id} first. */
@Repository
class JdbcPreferenceStore implements PreferenceStore {

    private final JdbcTemplate jdbc;

    JdbcPreferenceStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<PreferenceType, Channel> channelsOf(UUID userId) {
        var channels = new EnumMap<PreferenceType, Channel>(PreferenceType.class);
        jdbc.query(
                "SELECT type, channel FROM notification.preferences WHERE user_id = ?",
                rs -> {
                    var channel = Channel.valueOf(rs.getString("channel"));
                    PreferenceType.parse(rs.getString("type")).ifPresent(type -> channels.put(type, channel));
                },
                userId);
        return channels;
    }

    @Override
    public Map<UUID, Channel> channelsOf(Set<UUID> userIds, PreferenceType type) {
        var channels = new HashMap<UUID, Channel>();
        if (userIds.isEmpty()) {
            return channels;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT user_id, channel FROM notification.preferences"
                            + " WHERE user_id = ANY(?::uuid[]) AND type = ?");
                    statement.setArray(1, connection.createArrayOf("uuid", userIds.toArray(UUID[]::new)));
                    statement.setString(2, type.name());
                    return statement;
                },
                rs -> {
                    channels.put(rs.getObject("user_id", UUID.class), Channel.valueOf(rs.getString("channel")));
                });
        return channels;
    }

    @Override
    public void upsert(UUID userId, PreferenceType type, Channel channel, Instant now) {
        var at = Timestamp.from(now);
        jdbc.update(
                "INSERT INTO notification.preferences (user_id, type, channel, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?) ON CONFLICT (user_id, type) DO UPDATE SET channel = EXCLUDED.channel,"
                        + " updated_at = EXCLUDED.updated_at",
                userId,
                type.name(),
                channel.name(),
                at,
                at);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM notification.preferences WHERE user_id = ?", userId);
    }

    @Override
    public List<ExportedPreference> allOf(UUID userId) {
        return jdbc
                .query(
                        "SELECT type, channel, updated_at FROM notification.preferences WHERE user_id = ?",
                        (rs, n) -> new ExportedPreference(
                                rs.getString("type"),
                                Channel.valueOf(rs.getString("channel")),
                                rs.getTimestamp("updated_at").toInstant()),
                        userId)
                .stream()
                .sorted(Comparator.comparingInt(JdbcPreferenceStore::order))
                .toList();
    }

    private static int order(ExportedPreference preference) {
        return PreferenceType.parse(preference.type()).map(Enum::ordinal).orElse(Integer.MAX_VALUE);
    }
}
