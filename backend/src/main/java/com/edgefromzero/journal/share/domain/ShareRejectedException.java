package com.edgefromzero.journal.share.domain;

/** A share request the domain refuses (an unknown field, too many images); answered as {@code 400}. */
public class ShareRejectedException extends RuntimeException {

    public ShareRejectedException(String message) {
        super(message);
    }
}
