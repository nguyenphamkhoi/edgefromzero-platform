package com.edgefromzero.journal.rule.domain;

/**
 * A discipline rule a Trade's entry is checked against (JRN-13, Phase 3 plan decision 26): {@link #AFTER_LOSS}, an
 * entry less than N minutes after a losing Trade closed; {@link #MAX_PER_DAY}, an entry past the N-th of the Member's
 * calendar day. The name is stored in {@code trades.rule_flags} and {@code rule_alerts.rule}.
 */
public enum Rule {
    AFTER_LOSS,
    MAX_PER_DAY;

    /** The rule named {@code value}, or null for a blank one; any other name is an {@link IllegalArgumentException}. */
    public static Rule ofNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        for (var rule : values()) {
            if (rule.name().equals(value.strip())) {
                return rule;
            }
        }
        throw new IllegalArgumentException("rule must be AFTER_LOSS or MAX_PER_DAY.");
    }
}
