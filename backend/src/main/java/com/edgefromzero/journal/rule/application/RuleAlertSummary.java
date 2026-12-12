package com.edgefromzero.journal.rule.application;

import com.edgefromzero.journal.rule.domain.Rule;
import org.springframework.lang.Nullable;

/**
 * How the Trades that broke one rule turned out: {@code count} alerts, {@code closedCount} of their Trades closed, of
 * those {@code wins} (net above 0) and {@code losses} (below 0); {@code totalR} the sum of the closed Trades' R-multiples
 * (null when none has one); {@code netResult} the sum of their net results in {@code currency}, both null when no
 * Trade is closed or the closed Trades are in more than one currency.
 */
public record RuleAlertSummary(
        Rule rule,
        long count,
        long closedCount,
        long wins,
        long losses,
        @Nullable String totalR,
        @Nullable String netResult,
        @Nullable String currency) {

    /** A rule without alerts. */
    public static RuleAlertSummary none(Rule rule) {
        return new RuleAlertSummary(rule, 0, 0, 0, 0, null, null, null);
    }
}
