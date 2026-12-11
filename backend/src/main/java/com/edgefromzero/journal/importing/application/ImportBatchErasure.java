package com.edgefromzero.journal.importing.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Import batches (subscriber {@code journal.account-deletion}, decision 32), in the
 * subscriber's transaction: after the Trades that reference them, before the Trading accounts they reference.
 */
@Component
public class ImportBatchErasure {

    private final ImportBatchStore store;

    public ImportBatchErasure(ImportBatchStore store) {
        this.store = store;
    }

    /** Deletes every batch with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
