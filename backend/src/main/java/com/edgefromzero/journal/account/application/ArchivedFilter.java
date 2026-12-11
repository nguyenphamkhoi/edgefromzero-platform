package com.edgefromzero.journal.account.application;

import java.util.Locale;

/** Which Trading accounts a list holds: {@code archived=false} (the default), {@code true} or {@code all}. */
public enum ArchivedFilter {
    ACTIVE,
    ARCHIVED,
    ALL;

    /** The filter of the query value; null is the default, anything else unknown is an {@link IllegalArgumentException}. */
    public static ArchivedFilter of(String raw) {
        if (raw == null) {
            return ACTIVE;
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "false" -> ACTIVE;
            case "true" -> ARCHIVED;
            case "all" -> ALL;
            default -> throw new IllegalArgumentException("archived must be false, true or all.");
        };
    }
}
