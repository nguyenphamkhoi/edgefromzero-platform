package com.edgefromzero.journal.account.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Trading accounts (subscriber {@code journal.account-deletion}, decision 32), in the
 * subscriber's transaction with its inbox row; the tables that reference accounts are emptied before.
 */
@Component
public class TradingAccountErasure {

    private final TradingAccountStore store;

    public TradingAccountErasure(TradingAccountStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteOfUser(userId);
    }
}
