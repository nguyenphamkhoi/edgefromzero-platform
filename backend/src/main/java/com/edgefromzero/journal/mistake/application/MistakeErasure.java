package com.edgefromzero.journal.mistake.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Trade Mistakes and Mistakes (subscriber {@code journal.account-deletion}, decision 32),
 * in the subscriber's transaction with its inbox row; runs before the Trades are deleted, as {@code trade_mistakes}
 * references both.
 */
@Component
public class MistakeErasure {

    private final MistakeStore store;

    public MistakeErasure(MistakeStore store) {
        this.store = store;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
