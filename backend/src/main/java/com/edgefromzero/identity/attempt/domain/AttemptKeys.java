package com.edgefromzero.identity.attempt.domain;

/** Keys of {@code identity.attempt_counters} (at most 200 characters). */
public final class AttemptKeys {

    private AttemptKeys() {}

    public static String registerByIp(String ip) {
        return "register:ip:" + ip;
    }
}
