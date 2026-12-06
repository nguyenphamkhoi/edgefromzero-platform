package com.edgefromzero.notification.email.domain;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** When a failed delivery is tried again: after 1, 5 and 30 minutes; the fourth failure is final. */
public final class RetrySchedule {

    private static final List<Duration> DELAYS =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30));

    private RetrySchedule() {}

    /** The wait before the next attempt after {@code failedAttempts} failures, empty when the delivery is given up. */
    public static Optional<Duration> delayAfter(int failedAttempts) {
        if (failedAttempts < 1 || failedAttempts > DELAYS.size()) {
            return Optional.empty();
        }
        return Optional.of(DELAYS.get(failedAttempts - 1));
    }
}
