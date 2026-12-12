package com.edgefromzero.journal.mistake.domain;

/** The four groups of Mistakes (JRN-09), in the order the list and the pickers show them. */
public enum MistakeGroup {
    PLAN,
    EXECUTION,
    RISK,
    PSYCHOLOGY;

    /** The group named {@code value}; anything else is a {@link MistakeRejectedException}. */
    public static MistakeGroup of(String value) {
        for (var group : values()) {
            if (group.name().equals(value)) {
                return group;
            }
        }
        throw new MistakeRejectedException("group must be PLAN, EXECUTION, RISK or PSYCHOLOGY.");
    }
}
