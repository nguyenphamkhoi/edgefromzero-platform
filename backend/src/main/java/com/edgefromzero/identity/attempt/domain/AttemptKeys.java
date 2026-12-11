package com.edgefromzero.identity.attempt.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Keys of {@code identity.attempt_counters} (at most 200 characters). */
public final class AttemptKeys {

    private AttemptKeys() {}

    public static String registerByIp(String ip) {
        return "register:ip:" + ip;
    }

    public static String resendVerificationByAccount(java.util.UUID accountId) {
        return "resend:acct:" + accountId;
    }

    public static String resetByAccount(java.util.UUID accountId) {
        return "reset:acct:" + accountId;
    }

    /** {@code email} is the normalised (trimmed, lower-cased) address; only its SHA-256 goes into the key. */
    public static String loginByAccount(String email) {
        try {
            var sum = MessageDigest.getInstance("SHA-256").digest(email.getBytes(StandardCharsets.UTF_8));
            return "login:acct:" + HexFormat.of().formatHex(sum);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }

    /** Wrong current passwords of the signed-in member, for a password change and an email change (IDN-07). */
    public static String passwordByAccount(java.util.UUID accountId) {
        return "password:acct:" + accountId;
    }

    public static String loginByIp(String ip) {
        return "login:ip:" + ip;
    }

    /** Second-factor attempts per MFA ticket; {@code ticketHash} is the SHA-256 of the ticket, never the ticket. */
    public static String totpByTicket(String ticketHash) {
        return "totp:ticket:" + ticketHash;
    }

    /** Second-factor attempts per account: the login step, confirm and disable share it. */
    public static String totpByAccount(java.util.UUID accountId) {
        return "totp:acct:" + accountId;
    }
}
