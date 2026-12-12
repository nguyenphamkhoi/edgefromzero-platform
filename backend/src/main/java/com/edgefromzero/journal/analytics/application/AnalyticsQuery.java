package com.edgefromzero.journal.analytics.application;

import com.edgefromzero.journal.analytics.domain.ClosedTrade;
import com.edgefromzero.journal.trade.application.TradeFilter;
import java.util.List;
import java.util.UUID;

/**
 * The projection Analytics reads (JRN-10, decision 23): the owner's {@code CLOSED} Trades among those of the Trade
 * filter, with their account's currency, Setup, Instrument and Mistakes, in one query.
 */
public interface AnalyticsQuery {

    /** At most {@code limit} Closed trades of {@code userId} matching {@code filter}, ordered by {@code closed_at}, id. */
    List<ClosedTrade> closedTrades(UUID userId, TradeFilter filter, int limit);
}
