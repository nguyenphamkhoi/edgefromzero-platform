package com.edgefromzero.journal.instrument.domain;

/** A field of an Instrument breaks a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class InstrumentRejectedException extends RuntimeException {

    public InstrumentRejectedException(String message) {
        super(message);
    }
}
