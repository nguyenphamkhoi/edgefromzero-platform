package com.edgefromzero.journal.trade.domain;

import com.edgefromzero.journal.setup.domain.Timeframe;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The fields of a Trade its owner sets in every stage: account, Instrument, at most one Setup (null for none), direction,
 * timeframe (optional), planned levels, commission and swap (signed, 0 when not given) and the Tags.
 */
public record TradeTerms(
        UUID accountId,
        UUID instrumentId,
        UUID setupId,
        Direction direction,
        Timeframe timeframe,
        PlannedLevels planned,
        BigDecimal commission,
        BigDecimal swap,
        List<String> tags) {

    public TradeTerms {
        if (accountId == null || instrumentId == null || direction == null) {
            throw new TradeRejectedException("A trade needs accountId, instrumentId and direction.");
        }
        planned = planned == null ? PlannedLevels.NONE : planned;
        commission = commission == null ? BigDecimal.ZERO : commission;
        swap = swap == null ? BigDecimal.ZERO : swap;
        tags = tags == null ? List.of() : List.copyOf(tags);
    }
}
