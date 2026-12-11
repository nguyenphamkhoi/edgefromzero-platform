package com.edgefromzero.notification.inapp.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Notifications (subscriber {@code notification.account-deletion}, Phase 2 plan decision 33),
 * in the subscriber's transaction with its inbox row.
 */
@Component
public class NotificationErasure {

    private final NotificationStore store;

    NotificationErasure(NotificationStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteOfUser(userId);
    }
}
