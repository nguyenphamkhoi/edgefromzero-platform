package com.edgefromzero.journal.trade.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Trades part of the owner's data export, with their Exits and Tags (decision 32). */
@Component
public class TradeExport {

    private final TradeStore store;

    public TradeExport(TradeStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedTrade> tradesOf(UUID userId) {
        return store.findAllOf(userId).stream().map(ExportedTrade::of).toList();
    }
}
