package com.edgefromzero.journal.trade.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Trades with their Exits and Tags (subscriber {@code journal.account-deletion}, decision
 * 32), in the subscriber's transaction, before the accounts, Instruments and Setups they reference.
 */
@Component
public class TradeErasure {

    private final TradeStore store;

    public TradeErasure(TradeStore store) {
        this.store = store;
    }

    /** Deletes every Trade with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
