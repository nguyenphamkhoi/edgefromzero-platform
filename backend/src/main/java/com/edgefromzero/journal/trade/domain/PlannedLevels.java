package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;

/**
 * The plan's prices and size (Phase 3 plan, decision 7), shown next to the execution; each may be absent, but a
 * {@code PLANNED} Trade needs the entry, the SL and the size.
 */
public record PlannedLevels(BigDecimal entry, BigDecimal sl, BigDecimal tp, BigDecimal size) {

    public static final PlannedLevels NONE = new PlannedLevels(null, null, null, null);

    /** True when the entry, the SL and the size are set (what a {@code PLANNED} Trade needs). */
    public boolean complete() {
        return entry != null && sl != null && size != null;
    }
}
