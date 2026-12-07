package com.edgefromzero.identity.session.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** A refresh token: 256 random bits for the cookie, and the SHA-256 hash that is the only thing stored. */
public record RefreshTokenSecret(String raw, String hash) {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RAW_BYTES = 32;

    public static RefreshTokenSecret generate() {
        var bytes = new byte[RAW_BYTES];
        RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new RefreshTokenSecret(raw, hash(raw));
    }

    /** Lower-case hex SHA-256 (64 characters), the key of {@code identity.refresh_tokens}. */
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
        return "RefreshTokenSecret[raw=***, hash=" + hash + "]";
    }
}
