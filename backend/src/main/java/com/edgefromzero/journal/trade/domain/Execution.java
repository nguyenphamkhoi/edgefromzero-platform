package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What happened at the entry of an {@code OPEN} or {@code CLOSED} Trade: entry time, price and size are required; the
 * initial SL and TP (set at entry) and the final SL and TP (the last values) are optional.
 */
public record Execution(
        Instant openedAt,
        BigDecimal entryPrice,
        BigDecimal size,
        BigDecimal initialSl,
        BigDecimal initialTp,
        BigDecimal finalSl,
        BigDecimal finalTp) {

    public Execution {
        if (openedAt == null || entryPrice == null || size == null) {
            throw new TradeRejectedException("An open or closed trade needs openedAt, entryPrice and size.");
        }
    }
}
