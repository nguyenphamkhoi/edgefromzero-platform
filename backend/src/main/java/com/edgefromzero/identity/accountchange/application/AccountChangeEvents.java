package com.edgefromzero.identity.accountchange.application;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Event types, payloads, lifetime and link of IDN-07 (ARCHITECTURE 6.4, ADR 0025). */
public final class AccountChangeEvents {

    public static final String EMAIL_CHANGE_REQUESTED = "identity.user.email-change-requested";
    public static final String PASSWORD_AUDIT_ACTION = "user.password-changed";
    public static final String EMAIL_AUDIT_ACTION = "user.email-changed";
    public static final Duration EMAIL_CHANGE_LIFETIME = Duration.ofHours(24);

    private AccountChangeEvents() {}

    /** The link of the confirm email; the token travels in the fragment, so no server log or Referer holds it. */
    public static String confirmLink(String publicUrl, String rawToken) {
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/confirm-email-change#token=" + rawToken;
    }

    /** Sensitive: holds both addresses and a single-use link. */
    public record EmailChangeRequested(
            UUID userId, String oldEmail, String newEmail, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "EmailChangeRequested[userId=" + userId + ", ***]";
        }
    }
}
