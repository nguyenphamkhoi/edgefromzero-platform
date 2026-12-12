package com.edgefromzero.journal.analytics.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One point of the Equity curve: the cumulative R after the Closed trade {@code tradeId}, closed at {@code closedAt}. */
public record EquityPoint(UUID tradeId, Instant closedAt, BigDecimal cumulativeR) {}
