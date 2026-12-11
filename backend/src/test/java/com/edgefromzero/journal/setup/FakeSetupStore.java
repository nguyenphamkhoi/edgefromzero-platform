package com.edgefromzero.journal.setup;

import com.edgefromzero.journal.setup.application.ActiveFilter;
import com.edgefromzero.journal.setup.application.SetupStore;
import com.edgefromzero.journal.setup.domain.Setup;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** An in-memory {@link SetupStore} with the database's owner filter and order (by name, case-insensitively). */
public class FakeSetupStore implements SetupStore {

    private final Map<UUID, Setup> rows = new LinkedHashMap<>();

    private Stream<Setup> of(UUID userId, ActiveFilter filter) {
        return rows.values().stream()
                .filter(s -> s.userId().equals(userId))
                .filter(s -> filter == ActiveFilter.ALL || s.active() == (filter == ActiveFilter.ACTIVE))
                .sorted(Comparator.comparing((Setup s) -> s.details().name().toLowerCase(Locale.ROOT))
                        .thenComparing(s -> s.details().name())
                        .thenComparing(Setup::id));
    }

    @Override
    public Optional<Setup> findOwned(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(s -> s.userId().equals(userId));
    }

    @Override
    public List<Setup> pageOf(UUID userId, ActiveFilter filter, int page, int size) {
        return of(userId, filter).skip((long) page * size).limit(size).toList();
    }

    @Override
    public long count(UUID userId, ActiveFilter filter) {
        return of(userId, filter).count();
    }

    @Override
    public boolean nameTaken(UUID userId, String name, UUID exceptId) {
        return of(userId, ActiveFilter.ALL).anyMatch(s -> s.details().name().equals(name) && !s.id().equals(exceptId));
    }

    @Override
    public void insert(Setup setup, String actor) {
        rows.put(setup.id(), setup);
    }

    @Override
    public boolean update(Setup setup, long expectedVersion, String actor) {
        var stored = rows.get(setup.id());
        if (stored == null || stored.version() != expectedVersion) {
            return false;
        }
        setup.stored();
        rows.put(setup.id(), setup);
        return true;
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        return findOwned(userId, id).map(s -> rows.remove(id) != null).orElse(false);
    }

    @Override
    public List<Setup> findAllOf(UUID userId) {
        return of(userId, ActiveFilter.ALL).toList();
    }

    @Override
    public int deleteAllOf(UUID userId) {
        var mine = findAllOf(userId);
        mine.forEach(s -> rows.remove(s.id()));
        return mine.size();
    }
}
