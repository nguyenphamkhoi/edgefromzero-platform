package com.edgefromzero.journal.image.domain;

/** A Trade image's fields break a rule (stage, caption); answered as {@code 400 VALIDATION_FAILED}. */
public class ImageRejectedException extends RuntimeException {

    public ImageRejectedException(String message) {
        super(message);
    }
}
