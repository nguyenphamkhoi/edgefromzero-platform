package com.edgefromzero.forum.thread.domain;

/** A Thread's title or body breaks a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class ThreadRejectedException extends RuntimeException {

    public ThreadRejectedException(String message) {
        super(message);
    }
}
