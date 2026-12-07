package com.edgefromzero.identity.passwordreset.application;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Event types, payloads, lifetimes and links of IDN-06 (ARCHITECTURE 6.4, ADR 0025). */
public final class PasswordResetEvents {

    public static final String PASSWORD_RESET_REQUESTED = "identity.user.password-reset-requested";
    public static final String INVITED = "identity.user.invited";
    public static final String RESET_AUDIT_ACTION = "user.password-reset";
    public static final String INVITATION_AUDIT_ACTION = "user.invitation-accepted";
    public static final Duration RESET_LIFETIME = Duration.ofMinutes(30);
    public static final Duration INVITATION_LIFETIME = Duration.ofDays(7);

    private PasswordResetEvents() {}

    /** The link of a reset email; the token travels in the fragment, so no server log or Referer holds it. */
    public static String resetLink(String publicUrl, String rawToken) {
        return base(publicUrl) + "/reset-password#token=" + rawToken;
    }

    public static String invitationLink(String publicUrl, String rawToken) {
        return base(publicUrl) + "/accept-invitation#token=" + rawToken;
    }

    private static String base(String publicUrl) {
        return publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Sensitive: holds an address and a single-use link. */
    public record PasswordResetRequested(
            UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "PasswordResetRequested[userId=" + userId + ", ***]";
        }
    }

    /** Sensitive: holds an address and a single-use link. */
    public record Invited(UUID userId, String email, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "Invited[userId=" + userId + ", ***]";
        }
    }
}
