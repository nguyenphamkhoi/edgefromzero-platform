package com.edgefromzero.journal.review.application;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The Reviews part of the owner's data export, each with its lesson Post's id (decision 32). */
@Component
public class TradeReviewExport {

    private final TradeReviewStore store;

    public TradeReviewExport(TradeReviewStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public List<ExportedTradeReview> reviewsOf(UUID userId) {
        return store.findAllOf(userId).stream().map(ExportedTradeReview::of).toList();
    }
}
