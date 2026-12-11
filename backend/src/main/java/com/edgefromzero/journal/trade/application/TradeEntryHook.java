package com.edgefromzero.journal.trade.application;

/**
 * Runs when a Trade gets its entry ({@link TradeEntered}), inside the entry's transaction, so what it writes (a rule
 * flag, an alert, an outbox row) commits or rolls back with the entry. A Spring bean of the journal module implementing
 * it is called by {@link TradeService}; JRN-02 has none (JRN-13 adds the rule check).
 */
public interface TradeEntryHook {

    void entered(TradeEntered entered);
}
