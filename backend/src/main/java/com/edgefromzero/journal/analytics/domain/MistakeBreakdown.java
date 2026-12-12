package com.edgefromzero.journal.analytics.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One Mistake in Analytics: the {@code count} of Trades that carry it and the sum of their estimated costs in R
 * ({@code totalCostR}, null when none is estimated), with the Mistake's current name and group.
 */
public record MistakeBreakdown(UUID mistakeId, String name, String group, int count, BigDecimal totalCostR) {}
