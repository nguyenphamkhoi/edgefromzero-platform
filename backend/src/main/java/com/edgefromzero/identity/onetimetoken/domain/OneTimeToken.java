package com.edgefromzero.identity.onetimetoken.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/** Row of {@code identity.one_time_tokens}: only the SHA-256 hash of the token is stored, never the token. */
public record OneTimeToken(
        String tokenHash,
        TokenPurpose purpose,
        UUID userId,
        String dataJson,
        Instant expiresAt,
        Instant usedAt,
        Instant createdAt) {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RAW_BYTES = 32;

    /** A new token and the raw value that goes into the link; the raw value exists only here, in the event and the email. */
    public record Issued(String raw, OneTimeToken token) {

        @Override
        public String toString() {
            return "Issued[raw=***, token=" + token + "]";
        }
    }

    public static Issued issue(TokenPurpose purpose, UUID userId, String dataJson, Instant now, Duration lifetime) {
        var bytes = new byte[RAW_BYTES];
        RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new Issued(raw, new OneTimeToken(hash(raw), purpose, userId, dataJson, now.plus(lifetime), null, now));
    }

    /** Lower-case hex SHA-256 (64 characters), the key of the table. */
    public static String hash(String raw) {
        try {
            var sum = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(sum);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

    public boolean isUsableAt(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }
}
