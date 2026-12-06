package com.edgefromzero.identity.attempt.application;

import com.edgefromzero.identity.attempt.domain.AttemptState;
import java.time.Duration;
import java.time.Instant;

/** Attempt limits that survive a restart (table {@code identity.attempt_counters}, ADR 0006). */
public interface AttemptCounters {

    /**
     * Counts one attempt of {@code key} before any check, in one statement: inserts the key, or increments it, or starts a
     * new window at {@code now} when the old one is older than {@code window}. Returns the state after counting.
     */
    AttemptState hit(String key, Duration window, Instant now);
}
