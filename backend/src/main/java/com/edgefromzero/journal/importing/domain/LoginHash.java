package com.edgefromzero.journal.importing.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The SHA-256 of an MT5 login number as 64 lower-case hex digits (Phase 3 plan decision 14): what
 * {@code trading_accounts.login_number_hash} keeps instead of the number.
 */
public final class LoginHash {

    private LoginHash() {}

    public static String of(String login) {
        try {
            var digest =
                    MessageDigest.getInstance("SHA-256").digest(login.strip().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
