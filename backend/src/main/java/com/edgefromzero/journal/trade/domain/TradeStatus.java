package com.edgefromzero.journal.trade.domain;

/**
 * The stage of a Trade (Phase 3 plan, decision 9): {@code PLANNED} → {@code OPEN} → {@code CLOSED}, or
 * {@code PLANNED} → {@code CANCELLED}. {@code OPEN} and {@code CLOSED} follow from the Exits' sizes; a {@code CLOSED}
 * Trade never returns to {@code OPEN}.
 */
public enum TradeStatus {
    PLANNED,
    OPEN,
    CLOSED,
    CANCELLED;

    /** True for the stages with an entry ({@code OPEN}, {@code CLOSED}). */
    public boolean entered() {
        return this == OPEN || this == CLOSED;
    }
}
