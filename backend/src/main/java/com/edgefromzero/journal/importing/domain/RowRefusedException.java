package com.edgefromzero.journal.importing.domain;

/** One row of a report that is not imported; the message is its reason, shown to the owner. Other rows go on. */
public final class RowRefusedException extends RuntimeException {

    public RowRefusedException(String reason) {
        super(reason);
    }
}
