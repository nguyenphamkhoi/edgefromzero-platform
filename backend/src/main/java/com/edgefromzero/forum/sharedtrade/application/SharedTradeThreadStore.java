package com.edgefromzero.forum.sharedtrade.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** {@code forum.shared_trade_threads}: the Thread created for each Shared trade of the journal. */
public interface SharedTradeThreadStore {

    /** The Thread of the Shared trade, whatever its status; empty before it is created. */
    Optional<UUID> threadOf(UUID shareId);

    /** Links the Shared trade to its new Thread; false when it already has one ({@code ON CONFLICT DO NOTHING}). */
    boolean link(UUID shareId, UUID threadId, Instant now);
}
