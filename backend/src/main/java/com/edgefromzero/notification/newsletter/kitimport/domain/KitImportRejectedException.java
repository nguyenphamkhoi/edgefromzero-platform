package com.edgefromzero.notification.newsletter.kitimport.domain;

/** A Kit export the import refuses as a whole (MIG-04); the message never holds an address. */
public final class KitImportRejectedException extends RuntimeException {

    /** Why the file was refused. */
    public enum Reason {
        /** Not a readable CSV, no email column, or no status column without {@code assumeConfirmed}. */
        INVALID,
        /** More data rows than {@link KitSubscriberFile#MAX_ROWS}. */
        TOO_LARGE
    }

    private final Reason reason;

    public KitImportRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
