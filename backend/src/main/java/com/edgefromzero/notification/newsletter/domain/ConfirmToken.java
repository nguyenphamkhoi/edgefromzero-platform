package com.edgefromzero.notification.newsletter.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The Double opt-in token of a pending Subscriber (NTF-06, ADR 0026): 256 random bits, base64url without padding (43
 * characters) in the link's fragment, and the SHA-256 hash that is the only thing stored. Valid for {@link #VALIDITY}
 * and once. The raw token is a secret: {@code toString} hides it.
 */
public record ConfirmToken(String raw, String hash) {

    /** How long a confirmation link works. */
    public static final Duration VALIDITY = Duration.ofDays(7);

    /** Longer input is not a token of ours; it is refused like an unknown token without hashing it. */
    public static final int MAX_RAW_LENGTH = 128;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RAW_BYTES = 32;

    public static ConfirmToken generate() {
        var bytes = new byte[RAW_BYTES];
        RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new ConfirmToken(raw, hash(raw));
    }

    /** Lower-case hex SHA-256 (64 characters), the value of {@code confirm_token_hash}. */
    public static String hash(String raw) {
        try {
            var sum = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(sum);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

    /** Whether {@code raw} can be a token at all (not empty, not longer than {@link #MAX_RAW_LENGTH}). */
    public static boolean plausible(String raw) {
        return raw != null && !raw.isEmpty() && raw.length() <= MAX_RAW_LENGTH;
    }

    @Override
    public String toString() {
        return "ConfirmToken[raw=***, hash=" + hash + "]";
    }
}
