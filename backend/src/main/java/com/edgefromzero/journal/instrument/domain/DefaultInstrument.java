package com.edgefromzero.journal.instrument.domain;

/** One entry of the default list: its seed key and the values copied for a USD account. */
public record DefaultInstrument(String seedKey, InstrumentSpec spec) {}
