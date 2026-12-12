package com.edgefromzero.journal.instrument.application;

import com.edgefromzero.journal.instrument.domain.Instrument;
import com.edgefromzero.journal.money.domain.Decimals;
import java.util.UUID;

/**
 * An Instrument as its owner sees it; contract size, tick size and tick value (in the account currency) are decimal
 * strings; {@code version} is sent back with an edit.
 */
public record InstrumentView(
        UUID id,
        String symbol,
        String contractSize,
        String tickSize,
        String tickValue,
        int digits,
        String quoteCurrency,
        long version) {

    public static InstrumentView of(Instrument instrument, long version) {
        var spec = instrument.spec();
        return new InstrumentView(
                instrument.id(),
                spec.symbol(),
                Decimals.format(spec.contractSize()),
                Decimals.format(spec.tickSize()),
                Decimals.format(spec.tickValue()),
                spec.digits(),
                spec.quoteCurrency(),
                version);
    }

    public static InstrumentView of(Instrument instrument) {
        return of(instrument, instrument.version());
    }
}
