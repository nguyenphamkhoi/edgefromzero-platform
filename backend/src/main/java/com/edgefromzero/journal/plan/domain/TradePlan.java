package com.edgefromzero.journal.plan.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * The Plan of one Trade of {@code userId} (JRN-05): one per Trade, written in every status, replaced as a whole. Its
 * Setup is the Trade's {@code setup_id}.
 */
public record TradePlan(UUID tradeId, UUID userId, PlanDetails details, Instant createdAt, Instant updatedAt) {

    /** A Plan written now; {@code createdAt} of a stored Plan is kept by the store. */
    public static TradePlan written(UUID tradeId, UUID userId, PlanDetails details, Instant now) {
        return new TradePlan(tradeId, userId, details, now, now);
    }
}
