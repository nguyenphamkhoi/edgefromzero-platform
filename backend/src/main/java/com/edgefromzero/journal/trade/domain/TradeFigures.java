package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;

/**
 * The stored figures of a Trade in the account currency (decision 8): gross and net result and R-multiple of a
 * {@code CLOSED} Trade (null before), the initial risk once it has an entry with an initial SL; R is also null without
 * an initial SL or when it equals the entry.
 */
public record TradeFigures(BigDecimal grossResult, BigDecimal netResult, BigDecimal initialRisk, BigDecimal rMultiple) {

    public static final TradeFigures NONE = new TradeFigures(null, null, null, null);
}
