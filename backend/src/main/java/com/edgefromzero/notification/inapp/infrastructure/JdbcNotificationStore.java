package com.edgefromzero.notification.inapp.infrastructure;

import com.edgefromzero.common.id.Ids;
import com.edgefromzero.notification.inapp.application.NotificationStore;
import com.edgefromzero.notification.inapp.application.NotificationView;
import com.edgefromzero.notification.inapp.domain.NotificationLink;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@link NotificationStore} with plain SQL. The insert is one statement for every recipient (two arrays unnested side by
 * side); the reads filter on {@code user_id} first, so they use {@code notifications_user_idx}.
 */
@Repository
class JdbcNotificationStore implements NotificationStore {

    private static final String SYSTEM = "system";

    private static final String INSERT =
            "INSERT INTO notification.notifications (id, created_at, updated_at, created_by,"
                    + " updated_by, user_id, type, title, link, read_at, source_event_id)"
                    + " SELECT r.id, ?, ?, ?, ?, r.user_id, ?, ?, ?, NULL, ?"
                    + " FROM unnest(?::uuid[], ?::uuid[]) AS r(id, user_id)"
                    + " ON CONFLICT (user_id, source_event_id, type) DO NOTHING RETURNING user_id";

    private final JdbcTemplate jdbc;

    JdbcNotificationStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<UUID> insertAll(
            Set<UUID> recipients,
            NotificationType type,
            NotificationTitle title,
            NotificationLink link,
            UUID sourceEventId,
            Instant now) {
        // Sorted, so two transactions writing rows for the same Members take the unique-index locks in one order.
        var userIds = recipients.stream().sorted().toArray(UUID[]::new);
        var ids = new UUID[userIds.length];
        for (var i = 0; i < ids.length; i++) {
            ids[i] = Ids.newId();
        }
        var at = Timestamp.from(now);
        var written = new HashSet<UUID>();
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(INSERT);
                    statement.setTimestamp(1, at);
                    statement.setTimestamp(2, at);
                    statement.setString(3, SYSTEM);
                    statement.setString(4, SYSTEM);
                    statement.setString(5, type.name());
                    statement.setString(6, title.value());
                    statement.setString(7, link.value());
                    statement.setObject(8, sourceEventId);
                    statement.setArray(9, connection.createArrayOf("uuid", ids));
                    statement.setArray(10, connection.createArrayOf("uuid", userIds));
                    return statement;
                },
                rs -> {
                    written.add(rs.getObject("user_id", UUID.class));
                });
        return written;
    }

    @Override
    public Set<UUID> withUnreadLink(Set<UUID> userIds, NotificationType type, String link) {
        var found = new HashSet<UUID>();
        if (userIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            "SELECT DISTINCT user_id FROM notification.notifications WHERE user_id = ANY (?)"
                                    + " AND type = ? AND link = ? AND read_at IS NULL");
                    statement.setArray(1, connection.createArrayOf("uuid", userIds.toArray()));
                    statement.setString(2, type.name());
                    statement.setString(3, link);
                    return statement;
                },
                rs -> {
                    found.add(rs.getObject("user_id", UUID.class));
                });
        return found;
    }

    @Override
    public List<NotificationView> pageOf(UUID userId, boolean unreadOnly, int page, int size) {
        return jdbc.query(
                "SELECT id, type, title, link, read_at, created_at FROM notification.notifications WHERE user_id = ?"
                        + unread(unreadOnly)
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, n) -> view(rs),
                userId,
                size,
                (long) page * size);
    }

    @Override
    public long count(UUID userId, boolean unreadOnly) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM notification.notifications WHERE user_id = ?" + unread(unreadOnly),
                Long.class,
                userId);
        return count == null ? 0 : count;
    }

    @Override
    public boolean markRead(UUID userId, UUID notificationId, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                        "UPDATE notification.notifications SET"
                                + " updated_at = CASE WHEN read_at IS NULL THEN ? ELSE updated_at END,"
                                + " updated_by = CASE WHEN read_at IS NULL THEN ? ELSE updated_by END,"
                                + " read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = ?",
                        at,
                        userId.toString(),
                        at,
                        notificationId,
                        userId)
                == 1;
    }

    @Override
    public int markAllRead(UUID userId, Instant now) {
        var at = Timestamp.from(now);
        return jdbc.update(
                "UPDATE notification.notifications SET read_at = ?, updated_at = ?, updated_by = ?"
                        + " WHERE user_id = ? AND read_at IS NULL",
                at,
                at,
                userId.toString(),
                userId);
    }

    @Override
    public int deleteOlderThan(Instant cutoff, int batch) {
        return jdbc.update(
                "DELETE FROM notification.notifications WHERE id IN"
                        + " (SELECT id FROM notification.notifications WHERE created_at < ? LIMIT ?)",
                Timestamp.from(cutoff),
                batch);
    }

    @Override
    public int deleteOfUser(UUID userId) {
        return jdbc.update("DELETE FROM notification.notifications WHERE user_id = ?", userId);
    }

    @Override
    public List<DigestLine> unreadBetween(
            UUID userId, Set<NotificationType> types, Instant from, Instant to, int limit) {
        if (types.isEmpty()) {
            return List.of();
        }
        var names = types.stream().map(Enum::name).sorted().toArray(String[]::new);
        return jdbc.query(
                connection -> {
                    var statement = connection.prepareStatement("SELECT title, link FROM notification.notifications"
                            + " WHERE user_id = ? AND read_at IS NULL AND type = ANY (?) AND created_at > ?"
                            + " AND created_at <= ? ORDER BY created_at DESC, id DESC LIMIT ?");
                    statement.setObject(1, userId);
                    statement.setArray(2, connection.createArrayOf("varchar", names));
                    statement.setTimestamp(3, Timestamp.from(from));
                    statement.setTimestamp(4, Timestamp.from(to));
                    statement.setInt(5, limit);
                    return statement;
                },
                (rs, row) -> new DigestLine(rs.getString("title"), rs.getString("link")));
    }

    @Override
    public List<ExportedNotification> allOf(UUID userId) {
        return jdbc.query(
                "SELECT type, title, link, created_at, read_at FROM notification.notifications WHERE user_id = ?"
                        + " ORDER BY created_at, id",
                (rs, n) -> new ExportedNotification(
                        NotificationType.valueOf(rs.getString("type")),
                        rs.getString("title"),
                        rs.getString("link"),
                        rs.getTimestamp("created_at").toInstant(),
                        instant(rs.getTimestamp("read_at"))),
                userId);
    }

    private static String unread(boolean unreadOnly) {
        return unreadOnly ? " AND read_at IS NULL" : "";
    }

    private static NotificationView view(ResultSet rs) throws SQLException {
        return new NotificationView(
                rs.getObject("id", UUID.class),
                NotificationType.valueOf(rs.getString("type")),
                rs.getString("title"),
                rs.getString("link"),
                rs.getTimestamp("read_at") != null,
                rs.getTimestamp("created_at").toInstant());
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
