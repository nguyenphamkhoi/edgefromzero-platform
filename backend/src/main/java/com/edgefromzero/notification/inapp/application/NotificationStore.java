package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.notification.inapp.domain.NotificationLink;
import com.edgefromzero.notification.inapp.domain.NotificationTitle;
import com.edgefromzero.notification.inapp.domain.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** SQL of {@code notification.notifications} (NTF-01); every method runs in the caller's transaction. */
public interface NotificationStore {

    /**
     * One row per recipient, {@code ON CONFLICT (user_id, source_event_id, type) DO NOTHING}; returns the recipients whose
     * row was written (a recipient who already has this event's row of this type is not among them).
     */
    Set<UUID> insertAll(
            Set<UUID> recipients,
            NotificationType type,
            NotificationTitle title,
            NotificationLink link,
            UUID sourceEventId,
            Instant now);

    /**
     * FRM-12's flood control: those of {@code userIds} who have an unread row of this type with exactly this link.
     */
    Set<UUID> withUnreadLink(Set<UUID> userIds, NotificationType type, String link);

    /** The member's rows, newest first; {@code unreadOnly} keeps those with no {@code read_at}. */
    List<NotificationView> pageOf(UUID userId, boolean unreadOnly, int page, int size);

    long count(UUID userId, boolean unreadOnly);

    /** Sets {@code read_at} once; true when the row exists and belongs to the member (read already or not). */
    boolean markRead(UUID userId, UUID notificationId, Instant now);

    /** Sets {@code read_at} on the member's unread rows; returns how many. */
    int markAllRead(UUID userId, Instant now);

    /** Deletes at most {@code batch} rows created before {@code cutoff}; returns how many. */
    int deleteOlderThan(Instant cutoff, int batch);

    /** Deletes every row of the member (the account was deleted); returns how many. */
    int deleteOfUser(UUID userId);

    /**
     * NTF-05: the member's unread rows of {@code types} created after {@code from} and at or before {@code to}, newest
     * first, at most {@code limit}.
     */
    List<DigestLine> unreadBetween(UUID userId, Set<NotificationType> types, Instant from, Instant to, int limit);

    /** One unread row as a digest shows it: its title and its site-relative link. */
    record DigestLine(String title, String link) {}

    /** Every row of the member for the data export, oldest first. */
    List<ExportedNotification> allOf(UUID userId);

    /** One row of the data export. */
    record ExportedNotification(NotificationType type, String title, String link, Instant createdAt, Instant readAt) {}
}
