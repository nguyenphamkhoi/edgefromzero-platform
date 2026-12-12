package com.edgefromzero.journal.weeklyreview.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Weekly reviews (subscriber {@code journal.account-deletion}, decision 32), in the
 * subscriber's transaction with its inbox row. The rows reference no other table.
 */
@Component
public class WeeklyReviewErasure {

    private final WeeklyReviewStore store;

    public WeeklyReviewErasure(WeeklyReviewStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
