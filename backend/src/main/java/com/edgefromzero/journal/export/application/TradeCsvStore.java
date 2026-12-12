package com.edgefromzero.journal.export.application;

import com.edgefromzero.journal.trade.application.TradeFilter;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** The reads of the CSV export (JRN-14), always for one owner. */
public interface TradeCsvStore {

    /** The number of the owner's Trades matching {@code filter}, any status. */
    long count(UUID userId, TradeFilter filter);

    /**
     * The owner's Trades matching {@code filter}, newest entry first, streamed from one query and handed to
     * {@code batch} in batches of at most {@code batchSize} with their children read once per batch (no N+1).
     */
    void stream(UUID userId, TradeFilter filter, int batchSize, Consumer<List<TradeCsvRow>> batch);
}
