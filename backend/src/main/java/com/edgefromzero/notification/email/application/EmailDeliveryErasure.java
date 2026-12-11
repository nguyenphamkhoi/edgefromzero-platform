package com.edgefromzero.notification.email.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's email deliveries (IDN-13, subscriber {@code notification.account-deletion}). Phase 2 adds
 * the member's notifications, preferences and newsletter subscriptions here.
 */
@Component
public class EmailDeliveryErasure {

    private final EmailDeliveries deliveries;

    EmailDeliveryErasure(EmailDeliveries deliveries) {
        this.deliveries = deliveries;
    }

    /** Deletes every {@code email_deliveries} row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return deliveries.deleteOfUser(userId);
    }
}
