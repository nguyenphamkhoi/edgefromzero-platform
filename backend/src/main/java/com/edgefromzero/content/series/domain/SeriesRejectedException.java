package com.edgefromzero.content.series.domain;

/** A Series change breaks a field rule (CMS-04 section 3); answered as {@code 400 VALIDATION_FAILED}. */
public class SeriesRejectedException extends RuntimeException {

    public SeriesRejectedException(String message) {
        super(message);
    }
}
