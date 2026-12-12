package com.edgefromzero.journal.review.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * The Review of one closed Trade of {@code userId} (JRN-08): one per Trade, replaced as a whole. {@code reviewedAt} is
 * the first save's time and stays on later saves.
 */
public record TradeReview(
        UUID tradeId, UUID userId, ReviewDetails details, Instant reviewedAt, Instant createdAt, Instant updatedAt) {

    /**
     * The Review saved now: a first save takes {@code now} as its review time; a later one ({@code stored} present)
     * keeps the stored review and creation times.
     */
    public static TradeReview written(
            UUID tradeId, UUID userId, ReviewDetails details, TradeReview stored, Instant now) {
        if (stored == null) {
            return new TradeReview(tradeId, userId, details, now, now, now);
        }
        return new TradeReview(tradeId, userId, details, stored.reviewedAt(), stored.createdAt(), now);
    }
}
