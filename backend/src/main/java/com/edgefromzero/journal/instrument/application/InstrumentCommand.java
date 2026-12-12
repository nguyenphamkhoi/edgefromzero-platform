package com.edgefromzero.journal.instrument.application;

/** The fields of an Instrument as the request sent them, checked by {@code InstrumentSpec.of}. */
public record InstrumentCommand(
        String symbol, String contractSize, String tickSize, String tickValue, Integer digits, String quoteCurrency) {}
