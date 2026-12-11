package com.edgefromzero.journal.importing.domain;

/** A whole file the Import cannot read; {@link #reason()} says why, the message is shown to the owner. */
public final class ReportRejectedException extends RuntimeException {

    /** Why the file is refused. */
    public enum Reason {
        /** More than 5 MB or more than 5 000 data rows. */
        TOO_LARGE,
        /** Neither an HTML document with a "Positions" table nor a delimited text with a header line. */
        FORMAT_UNKNOWN,
        /** A required column is missing; the message names it. */
        LAYOUT_UNKNOWN
    }

    private final Reason reason;

    public ReportRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
