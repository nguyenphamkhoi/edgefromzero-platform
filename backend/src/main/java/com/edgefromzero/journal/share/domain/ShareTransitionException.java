package com.edgefromzero.journal.share.domain;

/** A status change a Shared trade does not allow (unsharing it twice). */
public class ShareTransitionException extends RuntimeException {

    public ShareTransitionException(String message) {
        super(message);
    }
}
