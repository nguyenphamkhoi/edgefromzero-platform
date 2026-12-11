package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.journal.mistake.domain.Mistake;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code journal.mistakes}; every method reads or writes the rows of {@code userId} only. */
public interface MistakeStore {

    /** A Mistake with the number of the owner's Trades that have it. */
    record Counted(Mistake mistake, long tradeCount) {}

    /** The owner's Mistakes (the retired ones too when asked) with their trade counts, by group, then name. */
    List<Counted> listOf(UUID userId, boolean includeRetired);

    /** How many Mistakes the owner keeps, retired ones included. */
    long count(UUID userId);

    /** True when the owner has a copy of any default. */
    boolean anyDefault(UUID userId);

    /**
     * Inserts each row unless one of the owner's unique keys already holds it ({@code ON CONFLICT DO NOTHING}: the seed
     * key, or a custom Mistake with the same name), so concurrent first reads copy each default once.
     */
    int insertIfAbsent(List<Mistake> mistakes, String actor);

    /** The owner's Mistake, locked for update until the transaction ends. */
    Optional<Mistake> lock(UUID userId, UUID id);

    /** The owner's Mistakes among {@code ids}, locked for update in id order (a merge locks both sides). */
    List<Mistake> lockAll(UUID userId, Collection<UUID> ids);

    /**
     * The owner's Mistakes among {@code ids}, share-locked, so a concurrent merge or retire waits for the reader's
     * transaction (or the reader waits and sees the new state).
     */
    List<Mistake> readShared(UUID userId, Collection<UUID> ids);

    /** The number of the owner's Trades that have the Mistake. */
    long tradeCount(UUID userId, UUID id);

    /** True when another Mistake of the owner than {@code exceptId} (null: any) has {@code name}, case ignored. */
    boolean nameTaken(UUID userId, String name, UUID exceptId);

    /** Throws {@link MistakeNameTakenException} when {@code mistakes_user_name_uq} refuses the name. */
    void insert(Mistake mistake, String actor);

    /** Writes group, name, retired and merged-into; throws {@link MistakeNameTakenException} as {@link #insert} does. */
    void update(Mistake mistake, String actor);

    /**
     * Moves the source's {@code trade_mistakes} rows to the target (decision 21): a Trade that has both keeps the
     * target's row with the costs added (null only when both are null, at most 100 R), the others are re-pointed. The
     * number of Trades the source was on.
     */
    int moveTradeRows(UUID userId, UUID sourceId, UUID targetId);

    /** Every Mistake of the owner with the Trades that have it, by group then name, for the data export. */
    List<ExportedMistake> exportOf(UUID userId);

    /** Deletes every {@code trade_mistakes} row, then every Mistake of the owner; the number of Mistakes deleted. */
    int deleteAllOf(UUID userId);
}
