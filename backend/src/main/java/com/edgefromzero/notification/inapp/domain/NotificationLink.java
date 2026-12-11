package com.edgefromzero.notification.inapp.domain;

/**
 * Where a Notification leads: a site-relative path such as {@code /forum/t/12/a-slug#reply-3}, at most {@link #MAX}
 * characters of printable ASCII. It starts with one {@code /}; {@code //host}, a backslash (browsers read {@code /\} as
 * {@code //}), an absolute URL, white space or control characters are refused with {@link IllegalArgumentException},
 * so the bell can never become an open redirect.
 */
public record NotificationLink(String value) {

    public static final int MAX = 300;

    public NotificationLink {
        if (!valid(value)) {
            throw new IllegalArgumentException("A notification link is a site-relative path starting with one /");
        }
    }

    public static NotificationLink of(String value) {
        return new NotificationLink(value);
    }

    private static boolean valid(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX) {
            return false;
        }
        if (value.charAt(0) != '/' || (value.length() > 1 && value.charAt(1) == '/')) {
            return false;
        }
        for (var i = 0; i < value.length(); i++) {
            var c = value.charAt(i);
            if (c <= 0x20 || c >= 0x7F || c == '\\') {
                return false;
            }
        }
        return true;
    }
}
