package com.edgefromzero.journal.trade.domain;

/**
 * What a Trade needs to know of its Plan when it gets its entry by hand (JRN-05, decision 16): whether the owner's
 * setting "require plan" is on, and whether the Trade has a complete Plan (thesis, invalidation and confidence).
 */
public record PlanRequirement(boolean required, boolean planComplete) {

    /** Nothing is checked: the setting is off, or the entry is exempt (an import, a Trade entered as closed). */
    public static final PlanRequirement NONE = new PlanRequirement(false, false);

    void check() {
        if (required && !planComplete) {
            throw new TradePlanRequiredException(
                    "Write a complete plan (thesis, invalidation and confidence) before this trade opens.");
        }
    }
}
