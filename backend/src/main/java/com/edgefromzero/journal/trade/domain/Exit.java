package com.edgefromzero.journal.trade.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One (partial) exit of a Trade with its money result in the account currency: computed from the prices (decision 8)
 * unless {@code resultEntered}, when the member or an import gave it.
 */
public record Exit(Instant exitedAt, BigDecimal price, BigDecimal size, BigDecimal result, boolean resultEntered) {}
