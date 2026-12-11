package com.edgefromzero.forum.reply.domain;

/** A Reply's body breaks a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class ReplyRejectedException extends RuntimeException {

    public ReplyRejectedException(String message) {
        super(message);
    }
}
