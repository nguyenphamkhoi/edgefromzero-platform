package com.edgefromzero.journal.rule.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Rule alerts (subscriber {@code journal.account-deletion}, decision 32), in the
 * subscriber's transaction, before the Trades they belong to.
 */
@Component
public class RuleAlertErasure {

    private final RuleAlertStore store;

    public RuleAlertErasure(RuleAlertStore store) {
        this.store = store;
    }

    /** Deletes every alert with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteAllOf(userId);
    }
}
