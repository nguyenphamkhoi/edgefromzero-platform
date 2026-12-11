package com.edgefromzero.notification.digest.application;

import com.edgefromzero.notification.digest.domain.DigestFrequency;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** SQL of {@code notification.digest_settings} and {@code digest_runs} (NTF-05); in the caller's transaction. */
public interface DigestStore {

    /** The Member's chosen frequency; empty without a row (weekly). */
    Optional<DigestFrequency> frequencyOf(UUID userId);

    /** Inserts the row or changes its frequency. */
    void upsert(UUID userId, DigestFrequency frequency, Instant now);

    /** The ids of the {@code DAILY} rows after {@code afterId} ({@code null}: from the start), in id order. */
    List<UUID> dailyAfter(UUID afterId, int limit);

    /** Those of {@code userIds} that have a {@code DAILY} row, in one statement. */
    Set<UUID> dailyAmong(Collection<UUID> userIds);

    /**
     * Inserts the run of a Member, period and run date, {@code ON CONFLICT DO NOTHING}; false when it was there already
     * (a rerun or a second instance).
     */
    boolean insertRun(UUID userId, DigestFrequency period, LocalDate periodStart, Instant now);

    /** Deletes the Member's setting and runs (the account was deleted); returns how many rows went. */
    int deleteOfUser(UUID userId);
}
