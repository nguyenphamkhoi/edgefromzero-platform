package com.edgefromzero.journal.setup.domain;

import java.util.Locale;

/** A chart timeframe a Setup is traded on, shortest first (the order a Setup stores and answers them in). */
public enum Timeframe {
    M1,
    M5,
    M15,
    M30,
    H1,
    H4,
    D1,
    W1,
    MN1;

    /** The timeframe of an API value; an unknown one is refused. */
    public static Timeframe of(String value) {
        if (value != null) {
            for (var timeframe : values()) {
                if (timeframe.name().equals(value.strip().toUpperCase(Locale.ROOT))) {
                    return timeframe;
                }
            }
        }
        throw new SetupRejectedException("timeframes must be values of M1 M5 M15 M30 H1 H4 D1 W1 MN1.");
    }
}
