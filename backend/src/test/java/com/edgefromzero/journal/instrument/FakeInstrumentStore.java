package com.edgefromzero.journal.instrument;

import com.edgefromzero.journal.instrument.application.ExportedInstrument;
import com.edgefromzero.journal.instrument.application.InstrumentInUseException;
import com.edgefromzero.journal.instrument.application.InstrumentStore;
import com.edgefromzero.journal.instrument.application.InstrumentSymbolTakenException;
import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.money.domain.Decimals;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** An in-memory {@link InstrumentStore} with the database's rules: the owner filter, the symbol and version checks. */
public class FakeInstrumentStore implements InstrumentStore {

    private final Map<UUID, Instrument> rows = new LinkedHashMap<>();
    private final Set<UUID> inUse = new HashSet<>();
    public boolean loseNextSymbolRace;

    public void put(Instrument instrument) {
        rows.put(instrument.id(), instrument);
    }

    public void markInUse(UUID id) {
        inUse.add(id);
    }

    public List<Instrument> of(UUID userId) {
        return mine(userId);
    }

    @Override
    public List<Instrument> page(UUID userId, int page, int size) {
        return mine(userId).stream().skip((long) page * size).limit(size).toList();
    }

    @Override
    public long count(UUID userId) {
        return mine(userId).size();
    }

    @Override
    public boolean any(UUID userId) {
        return !mine(userId).isEmpty();
    }

    @Override
    public Optional<Instrument> find(UUID userId, UUID id) {
        return Optional.ofNullable(rows.get(id)).filter(i -> i.userId().equals(userId));
    }

    @Override
    public boolean symbolTaken(UUID userId, String symbol, UUID except) {
        return rows.values().stream()
                .anyMatch(i -> i.userId().equals(userId)
                        && !i.id().equals(except)
                        && lower(i.spec().symbol()).equals(lower(symbol)));
    }

    @Override
    public void insert(Instrument instrument, String actor) {
        if (loseNextSymbolRace) {
            loseNextSymbolRace = false;
            throw new InstrumentSymbolTakenException(null);
        }
        rows.put(instrument.id(), instrument);
    }

    @Override
    public int insertIfAbsent(List<Instrument> instruments, String actor) {
        var inserted = 0;
        for (var instrument : instruments) {
            if (!symbolTaken(instrument.userId(), instrument.spec().symbol(), null)) {
                rows.put(instrument.id(), instrument);
                inserted++;
            }
        }
        return inserted;
    }

    @Override
    public boolean update(Instrument instrument, long expectedVersion, String actor) {
        if (loseNextSymbolRace) {
            loseNextSymbolRace = false;
            throw new InstrumentSymbolTakenException(null);
        }
        var stored = rows.get(instrument.id());
        if (stored == null
                || stored.version() != expectedVersion
                || !stored.userId().equals(instrument.userId())) {
            return false;
        }
        rows.put(
                instrument.id(),
                new Instrument(
                        instrument.id(),
                        instrument.userId(),
                        instrument.spec(),
                        instrument.seedKey(),
                        instrument.createdAt(),
                        instrument.updatedAt(),
                        expectedVersion + 1));
        return true;
    }

    @Override
    public boolean delete(UUID userId, UUID id) {
        if (find(userId, id).isEmpty()) {
            return false;
        }
        if (inUse.contains(id)) {
            throw new InstrumentInUseException(null);
        }
        rows.remove(id);
        return true;
    }

    @Override
    public List<ExportedInstrument> allOf(UUID userId) {
        return mine(userId).stream()
                .map(i -> new ExportedInstrument(
                        i.id(),
                        i.spec().symbol(),
                        Decimals.format(i.spec().contractSize()),
                        Decimals.format(i.spec().tickSize()),
                        Decimals.format(i.spec().tickValue()),
                        i.spec().digits(),
                        i.spec().quoteCurrency(),
                        i.seedKey() != null,
                        i.createdAt()))
                .toList();
    }

    @Override
    public int deleteOfUser(UUID userId) {
        var mine = mine(userId);
        mine.forEach(i -> rows.remove(i.id()));
        return mine.size();
    }

    private List<Instrument> mine(UUID userId) {
        var result = new ArrayList<Instrument>();
        for (var instrument : rows.values()) {
            if (instrument.userId().equals(userId)) {
                result.add(instrument);
            }
        }
        result.sort(Comparator.comparing((Instrument i) -> lower(i.spec().symbol())));
        return result;
    }

    private static String lower(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}
