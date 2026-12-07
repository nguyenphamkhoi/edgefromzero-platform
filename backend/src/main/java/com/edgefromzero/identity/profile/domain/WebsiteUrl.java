package com.edgefromzero.identity.profile.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;

/** A member's website link: an {@code http} or {@code https} URL with a host, at most 200 characters. */
public final class WebsiteUrl {

    public static final int MAX_LENGTH = 200;

    private WebsiteUrl() {}

    /** The trimmed URL, or empty when the value is blank (the link is cleared). */
    public static Optional<String> parse(String raw) {
        var value = raw.trim();
        if (value.isEmpty()) {
            return Optional.empty();
        }
        if (value.length() > MAX_LENGTH) {
            throw invalid();
        }
        try {
            var uri = new URI(value);
            var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
                throw invalid();
            }
        } catch (URISyntaxException e) {
            throw invalid();
        }
        return Optional.of(value);
    }

    private static ProfileRejectedException invalid() {
        return new ProfileRejectedException("The website must be an http or https link of at most 200 characters.");
    }
}
