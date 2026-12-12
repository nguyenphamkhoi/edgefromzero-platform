package com.edgefromzero.journal.trade.domain;

/** The Trade's status does not allow the step (decision 9); answered {@code 409 TRADE_TRANSITION_INVALID}. */
public class TradeTransitionException extends RuntimeException {

    public TradeTransitionException(String message) {
        super(message);
    }
}
