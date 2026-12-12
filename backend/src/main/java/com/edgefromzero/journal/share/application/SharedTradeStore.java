package com.edgefromzero.journal.share.application;

import com.edgefromzero.journal.share.domain.SharedTrade;
import com.edgefromzero.journal.trade.domain.TradeStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code journal.shared_trades}; every method that takes {@code userId} reads or writes only the owner's rows. */
public interface SharedTradeStore {

    /** Locks the owner's Trade row ({@code FOR UPDATE}) and answers its status; empty when it is not theirs. */
    Optional<TradeStatus> lockTrade(UUID userId, UUID tradeId);

    /** Whether the Trade has a {@code SHARED} share. */
    boolean sharedExists(UUID tradeId);

    void insert(SharedTrade share);

    /** The Shared trade {@code id}, whoever owns it (the facade's read). */
    Optional<SharedTrade> find(UUID id);

    /** The owner's Shared trade, locked; empty when it is another member's or does not exist. */
    Optional<SharedTrade> lockOwned(UUID userId, UUID id);

    /** The owner's {@code SHARED} shares of these Trades, locked. */
    List<SharedTrade> lockSharedOfTrades(UUID userId, Collection<UUID> tradeIds);

    /** Every {@code SHARED} share of the owner, locked. */
    List<SharedTrade> lockSharedOf(UUID userId);

    /** Writes the status and {@code unshared_at} of an unshared share. */
    void markUnshared(SharedTrade share);

    /** One page of the owner's shares, newest first. */
    List<SharedTrade> pageOf(UUID userId, int page, int size);

    long count(UUID userId);

    /** Every share of the owner, newest first (data export). */
    List<SharedTrade> findAllOf(UUID userId);

    /** Deletes every share of the owner; how many. */
    int deleteAllOf(UUID userId);
}
