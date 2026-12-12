package com.edgefromzero.journal.plan.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Plans with their checklist answers (subscriber {@code journal.account-deletion}, decision
 * 32), in the subscriber's transaction, before the Trades they belong to.
 */
@Component
public class TradePlanErasure {

    private final TradePlanStore store;

    public TradePlanErasure(TradePlanStore store) {
        this.store = store;
    }

    /** Deletes every Plan and answer with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
