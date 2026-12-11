package com.edgefromzero.journal.setup.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Setups (subscriber {@code journal.account-deletion}, decision 32), in the subscriber's
 * transaction with its inbox row; the Trades that reference Setups ({@code trades_setup_fk}) are deleted before.
 */
@Component
public class SetupErasure {

    private final SetupStore store;

    public SetupErasure(SetupStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
