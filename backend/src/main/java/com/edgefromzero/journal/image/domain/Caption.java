package com.edgefromzero.journal.image.domain;

/** A screenshot's caption: plain text, trimmed, at most 200 characters, no control characters; blank means none. */
public final class Caption {

    public static final int MAX = 200;

    private Caption() {}

    /** The trimmed caption or null; too long or with a control character is refused. */
    public static String of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        var caption = value.strip();
        if (caption.codePointCount(0, caption.length()) > MAX) {
            throw new ImageRejectedException("caption must be at most " + MAX + " characters.");
        }
        if (caption.codePoints().anyMatch(Character::isISOControl)) {
            throw new ImageRejectedException("caption must be one line of text.");
        }
        return caption;
    }
}
