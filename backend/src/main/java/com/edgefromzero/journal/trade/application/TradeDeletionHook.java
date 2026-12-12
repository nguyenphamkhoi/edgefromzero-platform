package com.edgefromzero.journal.trade.application;

import java.util.Collection;
import java.util.UUID;

/**
 * Runs before the owner's Trades {@code tradeIds} are deleted, inside the deleting transaction, for the child rows whose
 * deletion needs more than the foreign key's cascade: JRN-06 subtracts the images' bytes from the storage usage and
 * deletes their files after the commit. Called by {@link TradeService#deleteTrade} and by every other code that deletes
 * Trades (JRN-03's undo of an import).
 */
public interface TradeDeletionHook {

    void deleting(UUID userId, Collection<UUID> tradeIds);
}
