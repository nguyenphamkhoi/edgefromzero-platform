package com.edgefromzero.journal.analytics.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One {@code CLOSED} Trade as Analytics reads it (JRN-10, decision 23): its entry and close times, its stored net result
 * (in {@code currency}, its account's) and R-multiple ({@code rMultiple} null without an initial SL), its Setup ({@code
 * setupId} and {@code setupName} null without one), its Instrument and the Mistakes it carries.
 */
public record ClosedTrade(
        UUID id,
        Instant openedAt,
        Instant closedAt,
        BigDecimal netResult,
        BigDecimal rMultiple,
        String currency,
        UUID setupId,
        String setupName,
        UUID instrumentId,
        String symbol,
        List<TradeMistake> mistakes) {

    public ClosedTrade {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(openedAt, "openedAt");
        Objects.requireNonNull(closedAt, "closedAt");
        Objects.requireNonNull(netResult, "netResult");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(symbol, "symbol");
        mistakes = mistakes == null ? List.of() : List.copyOf(mistakes);
    }

    /**
     * A Mistake on the Trade, by its current row (a retired one by its name; a merged one's rows already point at the
     * target, decision 21); {@code costR} null when not estimated.
     */
    public record TradeMistake(UUID mistakeId, String name, String group, BigDecimal costR) {

        public TradeMistake {
            Objects.requireNonNull(mistakeId, "mistakeId");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(group, "group");
        }
    }
}
