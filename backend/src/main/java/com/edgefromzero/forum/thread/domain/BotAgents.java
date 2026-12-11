package com.edgefromzero.forum.thread.domain;

import java.util.List;
import java.util.Locale;

/**
 * The user agents whose view pings count nothing (Phase 2 decision 37): crawlers, link previews and scripted clients. A
 * request without a user agent is one of them. The view count sorts lists; it is not a statistic, so a short list is
 * enough.
 */
public final class BotAgents {

    private static final List<String> MARKERS = List.of(
            "bot",
            "crawler",
            "spider",
            "slurp",
            "crawl",
            "facebookexternalhit",
            "embedly",
            "preview",
            "headless",
            "lighthouse",
            "curl/",
            "wget/",
            "python-requests",
            "python-urllib",
            "httpclient",
            "okhttp",
            "go-http-client",
            "java/",
            "libwww",
            "axios/",
            "node-fetch");

    private BotAgents() {}

    /** True when {@code userAgent} is missing, blank or names a bot. */
    public static boolean isBot(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return true;
        }
        var agent = userAgent.toLowerCase(Locale.ROOT);
        return MARKERS.stream().anyMatch(agent::contains);
    }
}
