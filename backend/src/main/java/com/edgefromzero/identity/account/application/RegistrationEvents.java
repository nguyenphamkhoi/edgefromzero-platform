package com.edgefromzero.identity.account.application;

import java.time.Instant;
import java.util.UUID;

/** Event types and payloads of IDN-01 (ARCHITECTURE §6.4, ADR 0025). */
public final class RegistrationEvents {

    public static final String REGISTERED = "identity.user.registered";
    public static final String VERIFICATION_REQUESTED = "identity.user.verification-requested";
    public static final String REGISTRATION_REPEATED = "identity.user.registration-repeated";

    private RegistrationEvents() {}

    /** The link of a verification email; the token travels in the fragment, so no server log or Referer holds it. */
    public static String verificationLink(String publicUrl, String rawToken) {
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/verify-email#token=" + rawToken;
    }

    /** Ids only (no subscriber in Phase 1). */
    public record UserRegistered(UUID userId, String handle) {}

    /** Sensitive: holds an address and a single-use link. */
    public record VerificationRequested(UUID userId, String email, String displayName, String link, Instant expiresAt) {

        @Override
        public String toString() {
            return "VerificationRequested[userId=" + userId + ", ***]";
        }
    }

    /** Sensitive: holds an address. Answers a registration with an address that already has an account. */
    public record RegistrationRepeated(UUID userId, String email, String displayName) {

        @Override
        public String toString() {
            return "RegistrationRepeated[userId=" + userId + ", ***]";
        }
    }
}
