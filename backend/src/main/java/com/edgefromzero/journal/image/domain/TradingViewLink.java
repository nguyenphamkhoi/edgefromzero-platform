package com.edgefromzero.journal.image.domain;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A TradingView snapshot link (Phase 3 plan decision 19): {@code https://tradingview.com/x/<id>/} with {@code www.} and
 * the closing slash optional. It is stored and shown as a link; nothing ever requests or embeds it.
 */
public final class TradingViewLink {

    private static final Pattern VALID = Pattern.compile("^https://(www\\.)?tradingview\\.com/x/[A-Za-z0-9]+/?$");

    private TradingViewLink() {}

    /** The trimmed link when it is a snapshot link, else empty. */
    public static Optional<String> of(String value) {
        if (value == null) {
            return Optional.empty();
        }
        var link = value.strip();
        return VALID.matcher(link).matches() ? Optional.of(link) : Optional.empty();
    }
}
