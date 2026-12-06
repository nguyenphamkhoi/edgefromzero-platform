package com.edgefromzero.identity.attempt.domain;

import java.time.Duration;
import java.time.Instant;

/** The counter of one key after an attempt was counted: how many attempts the current window holds, and when it began. */
public record AttemptState(int count, Instant windowStart) {

    public boolean exceeds(int maxAttempts) {
        return count > maxAttempts;
    }

    /** The seconds a client must wait until the window ends (at least 1), for the {@code Retry-After} header. */
    public long retryAfterSeconds(Duration window, Instant now) {
        var seconds = Duration.between(now, windowStart.plus(window)).toSeconds();
        return Math.max(1, seconds);
    }
}
