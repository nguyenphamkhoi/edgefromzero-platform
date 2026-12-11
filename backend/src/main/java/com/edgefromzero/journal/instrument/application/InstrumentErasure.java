package com.edgefromzero.journal.instrument.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Instruments (subscriber {@code journal.account-deletion}, decision 32), in the subscriber's
 * transaction with its inbox row; the tables that reference Instruments are emptied before.
 */
@Component
public class InstrumentErasure {

    private final InstrumentStore store;

    public InstrumentErasure(InstrumentStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteOfUser(userId);
    }
}
