package com.edgefromzero.journal.share.application;

import com.edgefromzero.journal.trade.application.TradeDeletionHook;
import java.time.Clock;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * JRN-15's part of a Trade deletion (the owner's delete, JRN-03's undo): the Trade's {@code SHARED} share is unshared
 * first, by the owner, in the deleting transaction, so the forum hides its Thread; the share's row stays without its
 * Trade ({@code trade_id} becomes null), and the shared copy itself never changes.
 */
@Component
class SharedTradeCleanup implements TradeDeletionHook {

    private final SharedTradeStore store;
    private final ShareRecords records;
    private final Clock clock;

    SharedTradeCleanup(SharedTradeStore store, ShareRecords records, Clock clock) {
        this.store = store;
        this.records = records;
        this.clock = clock;
    }

    @Override
    public void deleting(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return;
        }
        var shares = store.lockSharedOfTrades(userId, tradeIds);
        if (shares.isEmpty()) {
            return;
        }
        var owner = records.owner(userId);
        var now = clock.instant();
        shares.forEach(share -> records.unshare(share, owner, now));
    }
}
