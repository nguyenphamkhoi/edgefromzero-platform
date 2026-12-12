package com.edgefromzero.notification.newsletter.domain;

/** Where a Subscriber stands on the Newsletter (NTF-06). Only {@code CONFIRMED} addresses receive Newsletter issues. */
public enum SubscriberStatus {
    /** Asked through the form; waits for the Double opt-in link. */
    PENDING,
    CONFIRMED,
    UNSUBSCRIBED;

    /**
     * What a form request does to an address in this state: a pending or unsubscribed address gets a new confirmation
     * link (an earlier one stops working); a confirmed address gets nothing, so the list cannot be used to email it.
     */
    public boolean sendsConfirmationOnRequest() {
        return this != CONFIRMED;
    }
}
