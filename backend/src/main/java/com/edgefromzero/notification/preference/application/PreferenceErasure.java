package com.edgefromzero.notification.preference.application;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's preferences and unsubscribe tokens (subscriber {@code notification.account-deletion},
 * Phase 2 plan decision 33), in the subscriber's transaction with its inbox row.
 */
@Component
public class PreferenceErasure {

    private final PreferenceStore preferences;
    private final UnsubscribeTokenStore tokens;

    PreferenceErasure(PreferenceStore preferences, UnsubscribeTokenStore tokens) {
        this.preferences = preferences;
        this.tokens = tokens;
    }

    /** Deletes every row with this {@code user_id}; a second call finds none. Returns how many rows went. */
    @Transactional
    public int eraseOf(UUID userId) {
        return preferences.deleteOfUser(userId) + tokens.deleteOfUser(userId);
    }
}
