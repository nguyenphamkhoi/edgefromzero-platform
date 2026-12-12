package com.edgefromzero.forum.facade;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * JRN-15: the Threads the forum created for the journal's Shared trades (ARCHITECTURE 6.1). One query per call, for a
 * page of the owner's shares.
 */
public interface SharedTradeThreads {

    /** The most ids one call takes. */
    int MAX_IDS = 100;

    /**
     * The visible Thread of each Shared trade of {@code shareIds} that has one; a share whose Thread is not created yet,
     * hidden or deleted is absent. More than {@link #MAX_IDS} ids is a programming error.
     */
    Map<UUID, ThreadRef> threadsOf(Set<UUID> shareIds);

    /** A Thread's address: {@code /forum/t/<number>/<slug>}. */
    record ThreadRef(long number, String slug) {}
}
