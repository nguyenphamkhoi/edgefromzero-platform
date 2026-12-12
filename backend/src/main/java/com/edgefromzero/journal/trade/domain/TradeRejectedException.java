package com.edgefromzero.journal.trade.domain;

/** A field of a Trade breaks its rule (format, range, the fields a stage needs); answered {@code 400}. */
public class TradeRejectedException extends RuntimeException {

    public TradeRejectedException(String message) {
        super(message);
    }
}
