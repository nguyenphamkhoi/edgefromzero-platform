package com.edgefromzero.journal.share.application;

import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes a deleted account's Shared trades (subscriber {@code journal.account-deletion}, decision 32, ADR 0032 point
 * 4): every {@code SHARED} share is unshared first (actor {@code system}, {@code journal.trade.unshared} written, the
 * public copies deleted after the commit), then every share row of the account is deleted, in the subscriber's
 * transaction.
 */
@Component
public class SharedTradeErasure {

    private final SharedTradeStore store;
    private final ShareRecords records;
    private final Clock clock;

    SharedTradeErasure(SharedTradeStore store, ShareRecords records, Clock clock) {
        this.store = store;
        this.records = records;
        this.clock = clock;
    }

    /** Unshares, then deletes; a second call finds nothing. Answers how many rows were deleted. */
    @Transactional
    public int eraseOf(UUID userId) {
        var now = clock.instant();
        store.lockSharedOf(userId).forEach(share -> records.unshare(share, ShareRecords.Actor.system(), now));
        return store.deleteAllOf(userId);
    }
}
