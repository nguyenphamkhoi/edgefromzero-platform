package com.edgefromzero.notification.newsletter.kitimport.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * What a Kit subscriber state becomes on the platform (Phase 4 plan, decision 16): a confirmed one a {@code CONFIRMED}
 * Subscriber, one that left or cannot be mailed an {@code UNSUBSCRIBED} one (kept so it is never mailed), one that never
 * confirmed nothing at all.
 */
public enum KitStatus {
    CONFIRMED,
    UNSUBSCRIBED,
    /** Never confirmed in Kit: not imported, kept nowhere. */
    SKIPPED;

    private static final Map<String, KitStatus> VALUES = Map.ofEntries(
            Map.entry("active", CONFIRMED),
            Map.entry("confirmed", CONFIRMED),
            Map.entry("cold", CONFIRMED),
            Map.entry("unsubscribed", UNSUBSCRIBED),
            Map.entry("cancelled", UNSUBSCRIBED),
            Map.entry("canceled", UNSUBSCRIBED),
            Map.entry("bounced", UNSUBSCRIBED),
            Map.entry("complained", UNSUBSCRIBED),
            Map.entry("blocked", UNSUBSCRIBED),
            Map.entry("inactive", UNSUBSCRIBED),
            Map.entry("unconfirmed", SKIPPED),
            Map.entry("pending", SKIPPED));

    /** The state of a Kit status value, case and surrounding spaces ignored; empty for any other value. */
    public static Optional<KitStatus> parse(String value) {
        return value == null
                ? Optional.empty()
                : Optional.ofNullable(VALUES.get(value.trim().toLowerCase(Locale.ROOT)));
    }
}
