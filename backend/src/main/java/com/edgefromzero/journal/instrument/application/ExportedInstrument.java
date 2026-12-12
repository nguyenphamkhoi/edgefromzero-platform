package com.edgefromzero.journal.instrument.application;

import java.time.Instant;
import java.util.UUID;

/** An Instrument in the owner's data export ({@code journal.json}); {@code fromDefaults} marks a copied default. */
public record ExportedInstrument(
        UUID id,
        String symbol,
        String contractSize,
        String tickSize,
        String tickValue,
        int digits,
        String quoteCurrency,
        boolean fromDefaults,
        Instant createdAt) {}
