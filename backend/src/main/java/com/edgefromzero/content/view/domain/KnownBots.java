package com.edgefromzero.content.view.domain;

import java.util.List;
import java.util.Locale;

/**
 * Known bots, whose pings are answered like any other but never counted as a View (CMS-13): an empty or missing
 * {@code User-Agent}, or one that contains one of {@link #MARKERS}, case-insensitive.
 */
public final class KnownBots {

    /** Parts of a user agent that mark a bot, in lower case. */
    public static final List<String> MARKERS = List.of(
            "bot", "crawler", "spider", "slurp", "facebookexternalhit", "headless", "curl", "wget", "python-requests");

    private KnownBots() {}

    public static boolean isBot(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return true;
        }
        var agent = userAgent.toLowerCase(Locale.ROOT);
        return MARKERS.stream().anyMatch(agent::contains);
    }
}
