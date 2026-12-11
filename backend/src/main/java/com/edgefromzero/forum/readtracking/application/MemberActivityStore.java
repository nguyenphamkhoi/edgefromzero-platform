package com.edgefromzero.forum.readtracking.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** Persistence of {@code forum.member_activity}, the Visit data (Phase 2 decision 21). */
public interface MemberActivityStore {

    /**
     * One upsert: a new row starts at one day visited; an existing one adds a day when {@code day} is after
     * {@code last_seen_on}, which becomes {@code day}.
     */
    void recordVisit(UUID userId, LocalDate day);

    /**
     * Adds one Reading minute and sets {@code last_counted_at} to {@code at} by one conditional {@code UPDATE}, only when
     * no minute was counted yet or the last one at or before {@code countedBy}; true when it counted. Parallel calls count
     * once.
     */
    boolean countReadingMinute(UUID userId, Instant at, Instant countedBy);

    Optional<ExportedActivity> find(UUID userId);

    /** Deletes the Member's row; the number deleted. */
    int delete(UUID userId);

    /** The Visit data in the Member's data export. */
    record ExportedActivity(int daysVisited, int readMinutes, LocalDate lastSeenOn) {}
}
