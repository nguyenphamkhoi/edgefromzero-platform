package com.edgefromzero.notification.preference.application;

import com.edgefromzero.notification.preference.application.PreferenceStore.ExportedPreference;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The preferences part of a member's data export (Phase 2 plan decision 33): the channels the Member set, with the
 * time of the last change. Never the unsubscribe tokens (only hashes are stored, and they are secrets).
 */
@Component
public class PreferenceExport {

    private final PreferenceStore store;

    PreferenceExport(PreferenceStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedPreference> preferencesOf(UUID userId) {
        return store.allOf(userId);
    }
}
