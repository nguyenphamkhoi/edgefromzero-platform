package com.edgefromzero.journal.plan.domain;

/**
 * An emotion a Member names before a Trade (JRN-05) and after it (JRN-08): the fixed list of Phase 3 plan decision 17.
 * Several may be chosen at once, with one intensity 1–5.
 */
public enum Emotion {
    CALM,
    CONFIDENT,
    FOCUSED,
    ANXIOUS,
    FEARFUL,
    GREEDY,
    FOMO,
    FRUSTRATED,
    BORED,
    TIRED,
    EXCITED;

    /** The emotion of an API value; an unknown one is refused. */
    public static Emotion of(String value) {
        if (value != null) {
            for (var emotion : values()) {
                if (emotion.name().equals(value)) {
                    return emotion;
                }
            }
        }
        throw new PlanRejectedException("emotions must be values of the fixed list (CALM … EXCITED).");
    }
}
