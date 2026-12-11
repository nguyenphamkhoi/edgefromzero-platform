package com.edgefromzero.identity.profile.domain;

import java.util.Optional;

/** A member's bio: plain text, at most 300 characters; control characters except newline are removed, then trimmed. */
public final class Bio {

    public static final int MAX_LENGTH = 300;

    private Bio() {}

    /** The cleaned bio, or empty when nothing is left (the bio is cleared). */
    public static Optional<String> parse(String raw) {
        var cleaned = raw.replace("\r\n", "\n")
                .codePoints()
                .filter(c -> c == '\n' || !Character.isISOControl(c))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .trim();
        if (cleaned.codePointCount(0, cleaned.length()) > MAX_LENGTH) {
            throw new ProfileRejectedException("The bio can have at most " + MAX_LENGTH + " characters.");
        }
        return cleaned.isEmpty() ? Optional.empty() : Optional.of(cleaned);
    }
}
