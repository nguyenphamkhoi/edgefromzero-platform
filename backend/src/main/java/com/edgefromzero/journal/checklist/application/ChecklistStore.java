package com.edgefromzero.journal.checklist.application;

import com.edgefromzero.journal.checklist.domain.ClosedTrade;
import java.util.List;
import java.util.UUID;

/** Reads of the Pre-trade checklist over {@code trades}, {@code trade_mistakes} and {@code mistakes}; owner's rows only. */
public interface ChecklistStore {

    /**
     * The owner's latest {@code limit} Closed trades over every account, by {@code closed_at} (newest first), each with
     * its active Mistakes (retired ones left out); one query.
     */
    List<ClosedTrade> latestClosedTrades(UUID userId, int limit);
}
