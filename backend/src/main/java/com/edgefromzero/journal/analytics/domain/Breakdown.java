package com.edgefromzero.journal.analytics.domain;

import java.math.BigDecimal;

/**
 * One row of a breakdown of Analytics (by Setup, Instrument, weekday or hour): its {@code key} (an id, {@code none}, a
 * weekday such as {@code MONDAY} or an hour {@code 0}–{@code 23}) and {@code label}, the Trades in it with their wins and
 * losses, the win rate (null without a win or a loss), the Expectancy and total in R over its Trades with an R-multiple
 * (null when none has one) and its net result (null without Trades or with mixed currencies). Decimals are rounded to 4
 * places {@code HALF_UP}.
 */
public record Breakdown(
        String key,
        String label,
        int tradeCount,
        int wins,
        int losses,
        BigDecimal winRate,
        BigDecimal expectancyR,
        BigDecimal totalR,
        BigDecimal netResult) {}
