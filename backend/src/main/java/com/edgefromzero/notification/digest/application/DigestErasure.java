package com.edgefromzero.notification.digest.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's digest setting and runs (subscriber {@code notification.account-deletion}, Phase 2 plan
 * decision 33), in the subscriber's transaction with its inbox row.
 */
@Component
public class DigestErasure {

    private final DigestStore store;

    DigestErasure(DigestStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. Returns how many rows went. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteOfUser(userId);
    }
}
