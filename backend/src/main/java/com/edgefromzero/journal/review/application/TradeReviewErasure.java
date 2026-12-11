package com.edgefromzero.journal.review.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Reviews (subscriber {@code journal.account-deletion}, decision 32), in the subscriber's
 * transaction, before the Trades they belong to.
 */
@Component
public class TradeReviewErasure {

    private final TradeReviewStore store;

    public TradeReviewErasure(TradeReviewStore store) {
        this.store = store;
    }

    /** Deletes every Review with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
