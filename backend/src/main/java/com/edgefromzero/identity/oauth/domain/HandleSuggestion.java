package com.edgefromzero.identity.oauth.domain;

import com.edgefromzero.identity.account.domain.DisplayName;
import com.edgefromzero.identity.account.domain.Handle;
import com.edgefromzero.identity.account.domain.ReservedHandles;
import java.util.Locale;

/** Turns what a provider gave into a valid handle and display name for a new account. */
public final class HandleSuggestion {

    private static final int MAX = 20;
    private static final int MIN = 3;

    private HandleSuggestion() {}

    /** The handle base: the email's local part, lower-cased, every other character an underscore, 3 to 20 characters. */
    public static String base(String email) {
        var local = email == null ? "" : email.substring(0, Math.max(email.indexOf('@'), 0));
        var cleaned =
                local.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (cleaned.length() < MIN) {
            cleaned = "user_" + cleaned;
        }
        return cleaned.length() > MAX ? cleaned.substring(0, MAX) : cleaned;
    }

    /**
     * The {@code attempt}-th candidate: the base itself first, then the base with 2, 3, ... appended (the base is cut so
     * the result stays within 20 characters). A reserved word gets a number too.
     */
    public static String candidate(String base, int attempt) {
        if (attempt <= 0) {
            return ReservedHandles.isReserved(base) ? withSuffix(base, 2) : base;
        }
        return withSuffix(base, attempt + 1);
    }

    private static String withSuffix(String base, int number) {
        var suffix = Integer.toString(number);
        var head = base.length() + suffix.length() > MAX ? base.substring(0, MAX - suffix.length()) : base;
        return head + suffix;
    }

    /** True when {@code candidate} passes the registration rules for handles. */
    public static boolean valid(String candidate) {
        try {
            new Handle(candidate);
            return true;
        } catch (RuntimeException rejected) {
            return false;
        }
    }

    /** The provider's name without characters a display name refuses, at most 50 characters; the handle when nothing is left. */
    public static String displayName(String providerName, String handle) {
        if (providerName != null) {
            var cleaned = providerName
                    .chars()
                    .filter(c -> !Character.isISOControl(c) && c != '<' && c != '>')
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                    .toString()
                    .trim();
            if (cleaned.codePointCount(0, cleaned.length()) > DisplayName.MAX_LENGTH) {
                cleaned = cleaned.substring(0, cleaned.offsetByCodePoints(0, DisplayName.MAX_LENGTH))
                        .trim();
            }
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        }
        return handle;
    }
}
