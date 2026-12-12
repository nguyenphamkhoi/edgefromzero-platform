package com.edgefromzero.journal.settings;

import com.edgefromzero.journal.settings.application.JournalSettingsStore;
import com.edgefromzero.journal.settings.domain.JournalSettings;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** An in-memory {@link JournalSettingsStore}: one entry per Member. */
public class FakeJournalSettingsStore implements JournalSettingsStore {

    public final Map<UUID, JournalSettings> rows = new HashMap<>();

    @Override
    public Optional<JournalSettings> find(UUID userId) {
        return Optional.ofNullable(rows.get(userId));
    }

    @Override
    public void save(UUID userId, JournalSettings settings, Instant now) {
        rows.put(userId, settings);
    }

    @Override
    public int deleteOf(UUID userId) {
        return rows.remove(userId) == null ? 0 : 1;
    }
}
