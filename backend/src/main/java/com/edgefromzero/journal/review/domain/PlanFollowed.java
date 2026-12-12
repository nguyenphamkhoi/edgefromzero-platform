package com.edgefromzero.journal.review.domain;

/** Whether the Trade went as its Plan said (JRN-08): yes, partly or no. */
public enum PlanFollowed {
    YES,
    PARTLY,
    NO;

    /** The value of an API string; a missing or unknown one is refused. */
    public static PlanFollowed of(String value) {
        if (value != null) {
            for (var followed : values()) {
                if (followed.name().equals(value)) {
                    return followed;
                }
            }
        }
        throw new ReviewRejectedException("planFollowed must be YES, PARTLY or NO.");
    }
}
