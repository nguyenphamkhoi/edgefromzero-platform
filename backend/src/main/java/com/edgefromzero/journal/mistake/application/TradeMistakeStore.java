package com.edgefromzero.journal.mistake.application;

import com.edgefromzero.journal.mistake.domain.ChosenMistake;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Persistence of {@code journal.trade_mistakes}; every method reads or writes the rows of {@code userId} only. */
public interface TradeMistakeStore {

    /**
     * Locks the owner's Trade row ({@code FOR NO KEY UPDATE}) so two replacements of its Mistakes run one after the
     * other; false when the owner has no such Trade.
     */
    boolean lockTrade(UUID userId, UUID tradeId);

    /** True when the owner has the Trade. */
    boolean tradeExists(UUID userId, UUID tradeId);

    /** The Mistakes on the owner's Trade, by group, then name. */
    List<TradeMistakeView> ofTrade(UUID userId, UUID tradeId);

    /** The ids of the Mistakes on the owner's Trade. */
    Set<UUID> mistakeIdsOf(UUID userId, UUID tradeId);

    /**
     * Makes {@code choices} the Trade's Mistakes: rows not chosen are deleted, chosen ones inserted or their cost
     * replaced (a kept row keeps its {@code created_at}).
     */
    void replace(UUID userId, UUID tradeId, List<ChosenMistake> choices, Instant now);
}
