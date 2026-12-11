package com.edgefromzero.journal.image.application;

import com.edgefromzero.common.storage.FileStorage;
import com.edgefromzero.journal.trade.application.TradeDeletionHook;
import java.time.Clock;
import java.util.Collection;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * JRN-06's part of deleting Trades (JRN-02's delete, JRN-03's undo of an import): in the deleting transaction, the
 * Trades' image rows are deleted and their bytes subtracted from the usage; the files go after the commit.
 */
@Component
class TradeImageCleanup implements TradeDeletionHook {

    private final TradeImageStore images;
    private final StorageUsageStore usage;
    private final FileStorage storage;
    private final Clock clock;

    TradeImageCleanup(TradeImageStore images, StorageUsageStore usage, FileStorage storage, Clock clock) {
        this.images = images;
        this.usage = usage;
        this.storage = storage;
        this.clock = clock;
    }

    @Override
    public void deleting(UUID userId, Collection<UUID> tradeIds) {
        if (tradeIds.isEmpty()) {
            return;
        }
        var deleted = images.deleteOfTrades(userId, tradeIds);
        TradeImageFiles.release(usage, storage, userId, deleted, clock.instant());
    }
}
