package com.edgefromzero.content.redirect.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A Redirect's path: always an internal Post path {@code /posts/<slug>/} of at most 100 characters (Phase 2 decision
 * 48), so a Redirect never leads off the site. The trailing slash is the canonical form; a path without it is read as
 * the same path.
 */
public record RedirectPath(String value) {

    /** The longest path, as {@code content.redirects} stores it. */
    public static final int MAX = 100;

    private static final String PREFIX = "/posts/";
    private static final Pattern SLUG = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    public RedirectPath {
        Objects.requireNonNull(value, "value");
        if (!valid(value)) {
            throw new RedirectRejectedException("A redirect path must be a post path /posts/<slug>/.");
        }
    }

    /** The path of the Post with {@code slug}. */
    public static RedirectPath ofSlug(String slug) {
        return new RedirectPath(PREFIX + slug + "/");
    }

    /**
     * The path {@code raw} names, with or without its trailing slash; refused when it is blank, longer than 100
     * characters or not a post path.
     */
    public static RedirectPath parse(String raw) {
        return tryParse(raw)
                .orElseThrow(() -> new RedirectRejectedException(
                        "A redirect path must be a post path /posts/<slug>/ of at most 100 characters."));
    }

    /** {@link #parse}, empty instead of refused. */
    public static Optional<RedirectPath> tryParse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        var path = raw.strip();
        if (!path.endsWith("/")) {
            path = path + "/";
        }
        return valid(path) ? Optional.of(new RedirectPath(path)) : Optional.empty();
    }

    /** The Slug the path names. */
    public String slug() {
        return value.substring(PREFIX.length(), value.length() - 1);
    }

    @Override
    public String toString() {
        return value;
    }

    private static boolean valid(String path) {
        return path.length() <= MAX
                && path.startsWith(PREFIX)
                && path.endsWith("/")
                && path.length() > PREFIX.length() + 1
                && SLUG.matcher(path.substring(PREFIX.length(), path.length() - 1))
                        .matches();
    }
}
