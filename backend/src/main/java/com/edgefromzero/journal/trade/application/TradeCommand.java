package com.edgefromzero.journal.trade.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The fields of a Trade as a create or edit request sent them (decimal strings, before the checks of the domain).
 * {@code planned} may be null; the execution fields are null for a planned Trade.
 */
public record TradeCommand(
        UUID accountId,
        UUID instrumentId,
        UUID setupId,
        String direction,
        String timeframe,
        Planned planned,
        Instant openedAt,
        String entryPrice,
        String size,
        String initialSl,
        String initialTp,
        String finalSl,
        String finalTp,
        String commission,
        String swap,
        List<String> tags) {

    /** The plan's prices and size; each may be null. */
    public record Planned(String entry, String sl, String tp, String size) {}

    /** One Exit as sent; {@code result} only when the member types the exit's money result. */
    public record ExitCommand(Instant exitedAt, String price, String size, String result) {}

    /** The entry of a planned Trade that opens. */
    public record OpenCommand(Instant openedAt, String entryPrice, String size, String initialSl, String initialTp) {}

    /** True when any execution field is set. */
    boolean hasExecution() {
        return openedAt != null
                || entryPrice != null
                || size != null
                || initialSl != null
                || initialTp != null
                || finalSl != null
                || finalTp != null;
    }
}
