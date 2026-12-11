package com.edgefromzero.forum.tag.domain;

/** A Tag's name, or the Tags of a Thread, break a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class TagRejectedException extends RuntimeException {

    public TagRejectedException(String message) {
        super(message);
    }
}
