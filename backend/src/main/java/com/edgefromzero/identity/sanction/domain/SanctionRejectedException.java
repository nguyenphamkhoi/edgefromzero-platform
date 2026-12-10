package com.edgefromzero.identity.sanction.domain;

/** A reason or an end date the sanction rules refuse; the message is safe to show. */
public class SanctionRejectedException extends RuntimeException {

    public SanctionRejectedException(String message) {
        super(message);
    }
}
