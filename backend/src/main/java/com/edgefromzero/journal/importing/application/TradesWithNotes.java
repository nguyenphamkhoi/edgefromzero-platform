package com.edgefromzero.journal.importing.application;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Which of the owner's Trades hold notes of one later feature (a plan, a review, images), so the undo's confirmation can
 * name how many created Trades it would take with it (decision 15). A Spring bean of the journal module implementing it
 * is asked by {@link ImportTrades#getMyImport}: JRN-05's (a Plan), JRN-06's (images or links) and JRN-08's (a review).
 */
public interface TradesWithNotes {

    /** The ids among {@code tradeIds} (all the owner's) that hold this feature's notes. */
    Set<UUID> withNotes(UUID userId, Collection<UUID> tradeIds);
}
