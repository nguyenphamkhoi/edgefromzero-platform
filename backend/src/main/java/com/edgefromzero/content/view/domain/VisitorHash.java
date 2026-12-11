package com.edgefromzero.content.view.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Objects;

/**
 * The Visitor hash of a View (CMS-13, Phase 2 decision 25): SHA-256 of the day's random salt, the UTC day, the client IP
 * and the user agent, as 64 lower-case hex characters. The parts are separated by a zero byte, so moving characters from
 * one part to the next gives another hash. The IP and the user agent go into the hash only; once the day's salt is
 * deleted the hash cannot be recomputed.
 */
public final class VisitorHash {

    public static final int SALT_BYTES = 32;

    private VisitorHash() {}

    /** The hash of one visitor on {@code day}; a null user agent counts as empty. */
    public static String of(byte[] salt, LocalDate day, String clientIp, String userAgent) {
        Objects.requireNonNull(salt, "salt");
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(clientIp, "clientIp");
        if (salt.length != SALT_BYTES) {
            throw new IllegalArgumentException("salt must be " + SALT_BYTES + " bytes");
        }
        var digest = sha256();
        digest.update(salt);
        digest.update((byte) 0);
        digest.update(day.toString().getBytes(StandardCharsets.US_ASCII));
        digest.update((byte) 0);
        digest.update(clientIp.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        digest.update((userAgent == null ? "" : userAgent).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from the JDK", e);
        }
    }
}
