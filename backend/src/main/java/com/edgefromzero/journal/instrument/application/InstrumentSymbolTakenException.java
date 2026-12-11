package com.edgefromzero.journal.instrument.application;

/** Thrown by the store when {@code instruments_user_symbol_uq} refused a write. */
public class InstrumentSymbolTakenException extends RuntimeException {

    public InstrumentSymbolTakenException(Throwable cause) {
        super("The instrument symbol is taken", cause);
    }
}
