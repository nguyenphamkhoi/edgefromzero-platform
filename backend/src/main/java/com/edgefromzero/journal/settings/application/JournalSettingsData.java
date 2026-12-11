package com.edgefromzero.journal.settings.application;

import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The journal settings in the owner's data export and the account deletion (decision 32): the stored row only (null in
 * the export when the Member never saved settings), deleted in the subscriber's transaction.
 */
@Component
public class JournalSettingsData {

    private final JournalSettingsStore store;

    public JournalSettingsData(JournalSettingsStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public @Nullable JournalSettingsView settingsOf(UUID userId) {
        return store.find(userId).map(JournalSettingsView::of).orElse(null);
    }

    /** Deletes the row with this {@code user_id}; a second call finds none. */
    @Transactional
    public int eraseOf(UUID userId) {
        return store.deleteOf(userId);
    }
}
