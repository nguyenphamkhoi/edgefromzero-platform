package com.edgefromzero.content.preview.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

/**
 * The token of a Preview link (CMS-15, Phase 2 decision 26): 256 random bits, base64url without padding ({@link
 * #RAW_LENGTH} characters) in the link's fragment (ADR 0026), and the SHA-256 hash that is the only thing stored. It
 * works for {@link #VALIDITY} and may be used any number of times until then. The raw token is a secret: {@code
 * toString} hides it.
 */
public record PreviewToken(String raw, String hash) {

    /** How long a Preview link works. */
    public static final Duration VALIDITY = Duration.ofDays(7);

    /** The length of a raw token: 32 bytes in base64url without padding. */
    public static final int RAW_LENGTH = 43;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RAW_BYTES = 32;

    public PreviewToken {
        Objects.requireNonNull(raw, "raw");
        Objects.requireNonNull(hash, "hash");
    }

    public static PreviewToken generate() {
        var bytes = new byte[RAW_BYTES];
        RANDOM.nextBytes(bytes);
        var raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new PreviewToken(raw, hash(raw));
    }

    /** Lower-case hex SHA-256 (64 characters), the value of {@code token_hash}. */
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
        return "PreviewToken[raw=***, hash=" + hash + "]";
    }
}
