package com.edgefromzero.journal.trade.domain;

/**
 * "Require plan" is on and the Trade has no complete Plan when it opens (JRN-05, decision 16); answered {@code 409
 * TRADE_PLAN_REQUIRED}.
 */
public class TradePlanRequiredException extends RuntimeException {

    public TradePlanRequiredException(String message) {
        super(message);
    }
}
