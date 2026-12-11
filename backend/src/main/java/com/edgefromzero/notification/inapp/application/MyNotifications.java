package com.edgefromzero.notification.inapp.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NTF-01: the signed-in Member reads their Notifications, counts the unread ones and marks one or all as read. Every
 * method reads or writes only {@code user_id = member}: another Member's Notification answers {@code 404}, as an unknown
 * one does. Any signed-in account may call these (a staff token without MFA included); no audit entry.
 */
@Service
public class MyNotifications {

    public static final int MAX_SIZE = 100;

    private final NotificationStore store;
    private final Clock clock;

    public MyNotifications(NotificationStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    /** Newest first; {@code unreadOnly} keeps the unread ones. {@code page} from 0, {@code size} 1–100. */
    @Transactional(readOnly = true)
    public NotificationPage listMyNotifications(UUID member, boolean unreadOnly, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException(
                    CommonErrorCode.VALIDATION_FAILED, "page must be 0 or more and size 1 to " + MAX_SIZE + ".");
        }
        var items = store.pageOf(member, unreadOnly, page, size);
        return new NotificationPage(items, page, size, store.count(member, unreadOnly));
    }

    @Transactional(readOnly = true)
    public UnreadCount countMyUnreadNotifications(UUID member) {
        return new UnreadCount(store.count(member, true));
    }

    /** Idempotent: a Notification already read stays read with its first time; absent or not the Member's is 404. */
    @Transactional
    public void markNotificationRead(UUID member, UUID notificationId) {
        if (!store.markRead(member, notificationId, clock.instant())) {
            throw new BusinessException(CommonErrorCode.NOT_FOUND, "Notification not found.");
        }
    }

    /** Marks the Member's unread Notifications; a second call marks none. */
    @Transactional
    public MarkedCount markAllNotificationsRead(UUID member) {
        return new MarkedCount(store.markAllRead(member, clock.instant()));
    }
}
