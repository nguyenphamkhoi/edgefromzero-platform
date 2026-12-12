package com.edgefromzero.notification.inapp;

import com.edgefromzero.notification.inapp.application.NotificationStore;
import com.edgefromzero.notification.inapp.application.NotificationView;
import com.edgefromzero.notification.inapp.domain.NotificationLink;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link NotificationStore} with the same rules as the SQL (unique per member, event and type). */
public class FakeNotificationStore implements NotificationStore {

    /** One stored row. */
    public static final class Row {
        public final UUID id = UUID.randomUUID();
        public final UUID userId;
        public final NotificationType type;
        public final String title;
        public final String link;
        public final UUID sourceEventId;
        public Instant createdAt;
        public Instant readAt;

        Row(UUID userId, NotificationType type, String title, String link, UUID sourceEventId, Instant createdAt) {
            this.userId = userId;
            this.type = type;
            this.title = title;
            this.link = link;
            this.sourceEventId = sourceEventId;
            this.createdAt = createdAt;
        }
    }

    public final List<Row> rows = new ArrayList<>();
    public final List<Integer> deleteBatches = new ArrayList<>();
    public Instant lastCutoff;

    @Override
    public Set<UUID> insertAll(
            Set<UUID> recipients,
            NotificationType type,
            NotificationTitle title,
            NotificationLink link,
            UUID sourceEventId,
            Instant now) {
        var written = new HashSet<UUID>();
        for (var recipient : recipients) {
            var exists = rows.stream()
                    .anyMatch(
                            r -> r.userId.equals(recipient) && r.type == type && r.sourceEventId.equals(sourceEventId));
            if (!exists) {
                rows.add(new Row(recipient, type, title.value(), link.value(), sourceEventId, now));
                written.add(recipient);
            }
        }
        return written;
    }

    @Override
    public Set<UUID> withUnreadLink(Set<UUID> userIds, NotificationType type, String link) {
        var found = new java.util.HashSet<UUID>();
        rows.stream()
                .filter(row ->
                        userIds.contains(row.userId) && row.type == type && row.link.equals(link) && row.readAt == null)
                .forEach(row -> found.add(row.userId));
        return found;
    }

    @Override
    public List<NotificationView> pageOf(UUID userId, boolean unreadOnly, int page, int size) {
        return rowsOf(userId, unreadOnly).stream()
                .sorted(Comparator.comparing((Row r) -> r.createdAt).reversed())
                .skip((long) page * size)
                .limit(size)
                .map(r -> new NotificationView(r.id, r.type, r.title, r.link, r.readAt != null, r.createdAt))
                .toList();
    }

    @Override
    public long count(UUID userId, boolean unreadOnly) {
        return rowsOf(userId, unreadOnly).size();
    }

    @Override
    public boolean markRead(UUID userId, UUID notificationId, Instant now) {
        for (var row : rows) {
            if (row.id.equals(notificationId) && row.userId.equals(userId)) {
                row.readAt = Objects.requireNonNullElse(row.readAt, now);
                return true;
            }
        }
        return false;
    }

    @Override
    public int markAllRead(UUID userId, Instant now) {
        var unread = rowsOf(userId, true);
        unread.forEach(r -> r.readAt = now);
        return unread.size();
    }

    @Override
    public int deleteOlderThan(Instant cutoff, int batch) {
        lastCutoff = cutoff;
        var old = rows.stream()
                .filter(r -> r.createdAt.isBefore(cutoff))
                .limit(batch)
                .toList();
        rows.removeAll(old);
        deleteBatches.add(old.size());
        return old.size();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var mine = rowsOf(userId, false);
        rows.removeAll(mine);
        return mine.size();
    }

    @Override
    public List<DigestLine> unreadBetween(
            UUID userId, Set<NotificationType> types, Instant from, Instant to, int limit) {
        return rowsOf(userId, true).stream()
                .filter(r -> types.contains(r.type) && r.createdAt.isAfter(from) && !r.createdAt.isAfter(to))
                .sorted(Comparator.comparing((Row r) -> r.createdAt).reversed())
                .limit(limit)
                .map(r -> new DigestLine(r.title, r.link))
                .toList();
    }

    @Override
    public List<ExportedNotification> allOf(UUID userId) {
        return rowsOf(userId, false).stream()
                .sorted(Comparator.comparing((Row r) -> r.createdAt))
                .map(r -> new ExportedNotification(r.type, r.title, r.link, r.createdAt, r.readAt))
                .toList();
    }

    private List<Row> rowsOf(UUID userId, boolean unreadOnly) {
        return rows.stream()
                .filter(r -> r.userId.equals(userId))
                .filter(r -> !unreadOnly || r.readAt == null)
                .toList();
    }
}
