package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;

/** The side of a Trade: a {@code LONG} gains when the price rises, a {@code SHORT} when it falls. */
public enum Direction {
    LONG,
    SHORT;

    /** The price move in the Trade's favour: {@code to - from} for a long, {@code from - to} for a short. */
    public BigDecimal favourableMove(BigDecimal from, BigDecimal to) {
        var move = to.subtract(from);
        return this == LONG ? move : move.negate();
    }

    /** The direction of an API value; an unknown one is refused. */
    public static Direction of(String value) {
        for (var direction : values()) {
            if (direction.name().equals(value)) {
                return direction;
            }
        }
        throw new TradeRejectedException("direction must be LONG or SHORT.");
    }
}
