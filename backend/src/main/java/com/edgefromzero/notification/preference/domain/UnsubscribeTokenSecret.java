package com.edgefromzero.notification.preference.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * An unsubscribe token (ADR 0030): 256 random bits, base64url without padding (43 characters) for the link, and the
 * SHA-256 hash that is the only thing stored. The raw token is a secret: {@code toString} hides it.
 */
public record UnsubscribeTokenSecret(String raw, String hash) {

    /** Longer input is not a token of ours; it is answered like an unknown token without hashing it. */
    public static final int MAX_RAW_LENGTH = 128;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RAW_BYTES = 32;

    public static UnsubscribeTokenSecret generate() {
        var bytes = new byte[RAW_BYTES];
        RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new UnsubscribeTokenSecret(raw, hash(raw));
    }

    /** Lower-case hex SHA-256 (64 characters), the key of {@code notification.unsubscribe_tokens}. */
    public static String hash(String raw) {
        try {
            var sum = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(sum);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

    @Override
    public String toString() {
        return "UnsubscribeTokenSecret[raw=***, hash=" + hash + "]";
    }
}
