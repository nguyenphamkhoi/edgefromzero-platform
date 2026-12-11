package com.edgefromzero.notification.digest.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * The time one digest run covers (NTF-05): the 24 hours (daily) or the 7 days (weekly) before the run, which ends at
 * {@code to}; {@code start} is the run's UTC date, the key of {@code digest_runs} that keeps a rerun from sending twice.
 */
public record DigestPeriod(DigestFrequency frequency, Instant from, Instant to, LocalDate start) {

    /** The period of a run of {@code frequency} at {@code now}. */
    public static DigestPeriod endingAt(DigestFrequency frequency, Instant now) {
        var length = frequency == DigestFrequency.DAILY ? Duration.ofDays(1) : Duration.ofDays(7);
        return new DigestPeriod(frequency, now.minus(length), now, LocalDate.ofInstant(now, ZoneOffset.UTC));
    }

    /** {@code daily} or {@code weekly}, for the email's subject and text. */
    public String label() {
        return frequency == DigestFrequency.DAILY ? "daily" : "weekly";
    }
}
