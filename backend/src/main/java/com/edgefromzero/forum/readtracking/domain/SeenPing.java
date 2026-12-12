package com.edgefromzero.forum.readtracking.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * One "seen" ping of a Thread page (FRM-15, Phase 2 decision 21): the Member has read up to Reply {@code lastReadNumber}
 * (0 = the first post only) at {@code at}. The position lies between 0 and the Thread's highest shown Reply number, so a
 * ping cannot probe hidden Replies; the visit day is the UTC date of {@code at}; a Reading minute is counted only when the
 * last one was counted at least 60 seconds before.
 */
public record SeenPing(int lastReadNumber, Instant at) {

    /** The least time between two counted Reading minutes of one Member. */
    public static final Duration READING_MINUTE = Duration.ofSeconds(60);

    public SeenPing {
        if (lastReadNumber < 0) {
            throw new ReadPositionRejectedException("lastReadNumber must be 0 or more.");
        }
    }

    /** Refuses a position above {@code highestNumber}, the Thread's highest shown Reply (0 when it has none). */
    public void checkWithin(int highestNumber) {
        if (lastReadNumber > highestNumber) {
            throw new ReadPositionRejectedException("lastReadNumber must be at most " + highestNumber + ".");
        }
    }

    /** The visit day: the UTC date of the ping. */
    public LocalDate day() {
        return LocalDate.ofInstant(at, ZoneOffset.UTC);
    }

    /** A Reading minute is counted when the last one was counted at or before this instant (or never). */
    public Instant minuteCountedBy() {
        return at.minus(READING_MINUTE);
    }
}
