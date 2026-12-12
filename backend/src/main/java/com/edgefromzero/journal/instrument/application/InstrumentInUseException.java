package com.edgefromzero.journal.instrument.application;

/** Thrown by the store when a foreign key of another journal table (a Trade) refused the delete of an Instrument. */
public class InstrumentInUseException extends RuntimeException {

    public InstrumentInUseException(Throwable cause) {
        super("The instrument is in use", cause);
    }
}
