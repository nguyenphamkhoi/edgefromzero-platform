package com.edgefromzero.journal.settings.application;

import com.edgefromzero.journal.settings.domain.JournalSettings;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code journal.rule_settings}: one row per Member, none until they save their settings. */
public interface JournalSettingsStore {

    /** The Member's stored settings; empty when they never saved any (the defaults apply). */
    Optional<JournalSettings> find(UUID userId);

    /** Inserts or replaces the Member's row. */
    void save(UUID userId, JournalSettings settings, Instant now);

    /** Deletes the Member's row and answers how many rows (0 or 1) (IDN-13). */
    int deleteOf(UUID userId);

    /** The Member's settings, the defaults when none are stored. */
    default JournalSettings of(UUID userId) {
        return find(userId).orElse(JournalSettings.DEFAULTS);
    }
}
