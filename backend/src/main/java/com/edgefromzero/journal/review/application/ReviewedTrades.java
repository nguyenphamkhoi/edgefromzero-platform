package com.edgefromzero.journal.review.application;

import com.edgefromzero.journal.importing.application.TradesWithNotes;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** JRN-08's part of the undo's confirmation (decision 15): the created Trades that hold a Review. */
@Component
public class ReviewedTrades implements TradesWithNotes {

    private final TradeReviewStore store;

    public ReviewedTrades(TradeReviewStore store) {
        this.store = store;
    }

    @Override
    public Set<UUID> withNotes(UUID userId, Collection<UUID> tradeIds) {
        return tradeIds.isEmpty() ? Set.of() : store.reviewedAmong(userId, tradeIds);
    }
}
