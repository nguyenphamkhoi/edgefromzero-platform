package com.edgefromzero.journal.instrument.application;

import com.edgefromzero.journal.instrument.domain.Instrument;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.lang.Nullable;

/** Persistence of {@code journal.instruments}; every method reads or writes the rows of {@code userId} only. */
public interface InstrumentStore {

    /** The owner's Instruments by symbol (case ignored), one page. */
    List<Instrument> page(UUID userId, int page, int size);

    long count(UUID userId);

    /** True when the owner has at least one Instrument. */
    boolean any(UUID userId);

    Optional<Instrument> find(UUID userId, UUID id);

    /** True when an Instrument of the owner other than {@code except} (null for none) has {@code symbol}, case ignored. */
    boolean symbolTaken(UUID userId, String symbol, @Nullable UUID except);

    /** Throws {@link InstrumentSymbolTakenException} when {@code instruments_user_symbol_uq} refuses the symbol. */
    void insert(Instrument instrument, String actor);

    /**
     * Inserts each row unless the owner already has its symbol ({@code ON CONFLICT DO NOTHING}), so concurrent calls
     * leave one row per symbol; the number of rows inserted.
     */
    int insertIfAbsent(List<Instrument> instruments, String actor);

    /**
     * Writes the specification when the stored version is {@code expectedVersion} and raises it by one; false when the
     * row is gone or its version moved. Throws {@link InstrumentSymbolTakenException} as {@link #insert} does.
     */
    boolean update(Instrument instrument, long expectedVersion, String actor);

    /** False when the owner has no such Instrument; throws {@link InstrumentInUseException} when a Trade uses it. */
    boolean delete(UUID userId, UUID id);

    /** Every Instrument of the owner by symbol, for the data export. */
    List<ExportedInstrument> allOf(UUID userId);

    /** Deletes every Instrument of the owner (the account deletion); the number of rows deleted. */
    int deleteOfUser(UUID userId);
}
