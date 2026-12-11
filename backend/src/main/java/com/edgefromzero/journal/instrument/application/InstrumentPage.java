package com.edgefromzero.journal.instrument.application;

import java.util.List;

/** One page of the owner's Instruments by symbol: {@code page} from 0, {@code size} 1–100. */
public record InstrumentPage(List<InstrumentView> items, int page, int size, long total) {}
