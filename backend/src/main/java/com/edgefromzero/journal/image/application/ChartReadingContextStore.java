package com.edgefromzero.journal.image.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What a reading needs besides the image (JRN-07); every method reads only the given owner's rows. */
public interface ChartReadingContextStore {

    /** The server offset in minutes of the trading account of the owner's Trade; empty when there is no such Trade. */
    Optional<Integer> serverOffsetMinutesOf(UUID userId, UUID tradeId);

    /** The owner's Instrument symbols. */
    List<String> instrumentSymbolsOf(UUID userId);
}
