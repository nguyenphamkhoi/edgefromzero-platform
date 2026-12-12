package com.edgefromzero.journal.importing.domain;

/**
 * What an Import does with one row: creates a Trade, updates the Trade of the same account and position id in its
 * execution fields, or refuses the row with a reason.
 */
public enum RowOutcome {
    CREATE,
    UPDATE,
    REFUSED
}
