package com.edgefromzero.forum.category.domain;

/** Who may start Threads in a Category: every Member who may write, or Staff only ({@code FORUM_MODERATE}). */
public enum WhoCanStart {
    EVERYONE,
    STAFF;

    /** The value of a request; anything else is refused as a validation error. */
    public static WhoCanStart of(String value) {
        if (value != null) {
            for (var candidate : values()) {
                if (candidate.name().equals(value)) {
                    return candidate;
                }
            }
        }
        throw new CategoryRejectedException("whoCanStart must be EVERYONE or STAFF.");
    }
}
