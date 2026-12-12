package com.edgefromzero.journal.instrument.domain;

import java.util.List;

/**
 * The default Instruments copied into a Member's own list on first use (JRN-01 §3, Phase 3 plan decision 6), with values
 * for a USD account: contract size / tick size / tick value / digits / quote currency. The Instruments page asks the
 * Member to match them to their broker's specification.
 */
public final class DefaultInstruments {

    public static final List<DefaultInstrument> ALL = List.of(
            entry("XAUUSD", "100", "0.01", "1", 2, "USD"),
            entry("EURUSD", "100000", "0.00001", "1", 5, "USD"),
            entry("GBPUSD", "100000", "0.00001", "1", 5, "USD"),
            entry("USDJPY", "100000", "0.001", "0.67", 3, "JPY"),
            entry("US30", "1", "0.01", "0.01", 2, "USD"),
            entry("NAS100", "1", "0.01", "0.01", 2, "USD"),
            entry("BTCUSD", "1", "0.01", "0.01", 2, "USD"));

    private DefaultInstruments() {}

    private static DefaultInstrument entry(
            String symbol, String contractSize, String tickSize, String tickValue, int digits, String quoteCurrency) {
        return new DefaultInstrument(
                symbol, InstrumentSpec.of(symbol, contractSize, tickSize, tickValue, digits, quoteCurrency));
    }
}
