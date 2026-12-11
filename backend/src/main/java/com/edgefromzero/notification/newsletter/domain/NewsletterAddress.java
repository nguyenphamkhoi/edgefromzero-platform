package com.edgefromzero.notification.newsletter.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The address of a Subscriber, trimmed and lower-cased, at most 254 characters (the same shape rule as an account's
 * address). The address is personal data: {@code toString} hides it, and it is never logged.
 */
public record NewsletterAddress(String value) {

    public static final int MAX_LENGTH = 254;
    private static final int MAX_LOCAL_LENGTH = 64;
    private static final Pattern SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+$");

    public NewsletterAddress {
        if (value == null || !value.equals(normalise(value)) || !valid(value)) {
            throw new IllegalArgumentException("Not a normalised email address");
        }
    }

    /** The normalised address, or empty when the input is not an email address. */
    public static Optional<NewsletterAddress> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        var value = normalise(input);
        return valid(value) ? Optional.of(new NewsletterAddress(value)) : Optional.empty();
    }

    private static String normalise(String input) {
        return input.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean valid(String value) {
        return value.length() <= MAX_LENGTH && SHAPE.matcher(value).matches() && value.indexOf('@') <= MAX_LOCAL_LENGTH;
    }

    @Override
    public String toString() {
        return "NewsletterAddress[***]";
    }
}
