package com.edgefromzero.notification.preference.domain;

/**
 * How a Member hears of one notification type (Phase 2 plan decision 10): {@link #IN_APP} a row in the bell,
 * {@link #EMAIL} the row and an email, {@link #DIGEST} the row and a line in the next digest (NTF-05), {@link #OFF}
 * nothing.
 */
public enum Channel {
    IN_APP,
    EMAIL,
    DIGEST,
    OFF;

    /** True when {@code notify} writes a row for this channel. */
    public boolean writesRow() {
        return this != OFF;
    }
}
