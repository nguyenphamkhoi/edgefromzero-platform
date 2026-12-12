package com.edgefromzero.content.importing.domain;

/**
 * What the import did, or would do on a dry run, with one Post or Series of the Import bundle (MIG-01 section 2).
 * {@code DRAFTED} is a Post created or updated as a Draft because its body holds a source credit (decision 24).
 */
public enum ImportOutcome {
    CREATED,
    UPDATED,
    UNCHANGED,
    DRAFTED,
    REFUSED;

    /** True when the import writes something for this outcome (and the real import sends the Post). */
    public boolean writes() {
        return this == CREATED || this == UPDATED || this == DRAFTED;
    }
}
