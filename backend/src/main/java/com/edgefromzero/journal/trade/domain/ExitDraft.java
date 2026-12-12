package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;
import java.time.Instant;

/** An Exit as sent: time, price and size, and its money result when the member or an import gives it (else null). */
public record ExitDraft(Instant exitedAt, BigDecimal price, BigDecimal size, BigDecimal result) {

    public ExitDraft {
        if (exitedAt == null || price == null || size == null) {
            throw new TradeRejectedException("An exit needs exitedAt, price and size.");
        }
    }
}
