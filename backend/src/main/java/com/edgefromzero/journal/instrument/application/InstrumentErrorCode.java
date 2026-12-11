package com.edgefromzero.journal.instrument.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of Instruments (JRN-01). */
public enum InstrumentErrorCode implements ErrorCode {
    /** No Instrument of the caller has this id; another member's Instrument answers the same. */
    INSTRUMENT_NOT_FOUND(HttpStatus.NOT_FOUND),
    /** Another Instrument of the caller has this symbol (case ignored), also under concurrency. */
    INSTRUMENT_SYMBOL_TAKEN(HttpStatus.CONFLICT),
    /** A Trade uses the Instrument ({@code trades_instrument_fk}, Phase 3 plan decision 34). */
    INSTRUMENT_IN_USE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    InstrumentErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
