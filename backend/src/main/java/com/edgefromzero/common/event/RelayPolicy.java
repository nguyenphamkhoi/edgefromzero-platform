package com.edgefromzero.common.event;

import java.time.Duration;

/** The retry rules of the relay (ADR 0004), free of Spring and the database so unit tests can reach every branch. */
final class RelayPolicy {

    /** A row gets this many delivery rounds; the third failed round gives a dead letter. */
    static final int MAX_FAILED_ROUNDS = 3;

    static final Duration FIRST_BACKOFF = Duration.ofSeconds(1);
    static final Duration MAX_BACKOFF = Duration.ofMinutes(5);

    /** What a round decides for one outbox row. */
    enum Next {
        /** Every matching subscriber returned or has a dead letter: the row is done. */
        FINISH,
        /** A subscriber failed and rounds are left: try again after the backoff. */
        RETRY
    }

    private RelayPolicy() {}

    /** The wait after {@code failedRounds} failed rounds: 1 s, doubling, at most 5 minutes. */
    static Duration backoff(int failedRounds) {
        if (failedRounds < 1) {
            throw new IllegalArgumentException("failedRounds starts at 1");
        }
        var shift = Math.min(failedRounds - 1, 30);
        var delay = FIRST_BACKOFF.multipliedBy(1L << shift);
        return delay.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : delay;
    }

    /** A contract error (wrong or missing data in the event) never succeeds on a retry. */
    static boolean isContractError(Throwable failure) {
        return failure instanceof IllegalArgumentException;
    }

    /**
     * @param failedRoundsAfterThis the failed rounds of the row, counting this one
     * @param retryableFailures subscribers that failed with something other than a contract error
     */
    static Next next(int failedRoundsAfterThis, int retryableFailures) {
        if (retryableFailures == 0 || failedRoundsAfterThis >= MAX_FAILED_ROUNDS) {
            return Next.FINISH;
        }
        return Next.RETRY;
    }

    /** The class name, and the message only for our own classes: a library's message may hold personal data. */
    static String describe(Throwable failure) {
        var text = failure.getClass().getName();
        if (text.startsWith("com.edgefromzero.") && failure.getMessage() != null) {
            text += ": " + failure.getMessage();
        }
        return text.length() > 4000 ? text.substring(0, 4000) : text;
    }
}
