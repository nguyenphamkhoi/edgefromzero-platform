package com.edgefromzero.journal.trade.application;

import com.edgefromzero.journal.trade.domain.TradeSource;
import java.time.Instant;
import java.util.UUID;

/**
 * A Trade got its entry (Phase 3 plan, decision 26): a planned Trade opened, or a Trade created as {@code OPEN} or
 * {@code CLOSED}. Handed to every {@link TradeEntryHook} in the transaction of the entry; JRN-13's rule check is the
 * first hook, and JRN-03 hands the Trades of an import over in entry order.
 */
public record TradeEntered(UUID userId, UUID tradeId, Instant openedAt, TradeSource source) {}
