package com.edgefromzero.journal.trade.domain;

/**
 * The Exits do not fit the Trade (decision 9): their sizes sum to more than the Trade's size, one is before the entry, or
 * one has a size of 0 or less; answered {@code 409 TRADE_EXITS_INVALID}.
 */
public class TradeExitsInvalidException extends RuntimeException {

    public TradeExitsInvalidException(String message) {
        super(message);
    }
}
