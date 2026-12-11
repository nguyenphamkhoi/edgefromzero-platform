package com.edgefromzero.journal.checklist.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A Closed trade as the Pre-trade checklist counts it: when it closed and its active Mistakes (retired ones are left
 * out by the reader). A Trade without Mistakes still takes one of the 30 places.
 */
public record ClosedTrade(UUID tradeId, Instant closedAt, List<UsedMistake> mistakes) {

    public ClosedTrade {
        mistakes = List.copyOf(mistakes);
    }

    /** One active Mistake marked on the Trade, by its current id (a merge moves the Trade's row to the target). */
    public record UsedMistake(UUID mistakeId, String name) {}
}
