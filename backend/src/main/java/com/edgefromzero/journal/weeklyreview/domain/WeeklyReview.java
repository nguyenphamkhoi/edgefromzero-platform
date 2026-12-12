package com.edgefromzero.journal.weeklyreview.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A Weekly review (JRN-11): one per Member and {@link IsoWeek}, owned by {@code userId} and seen by nobody else. It holds
 * the week's bounds in the Member's time zone at creation, the {@link WeekSnapshot} (refreshed by {@link #recompute}
 * until the review is completed) and the owner's notes and focus for the next week. Completing sets
 * {@code completedAt}; reopening clears it.
 */
public final class WeeklyReview {

    private final UUID id;
    private final UUID userId;
    private final IsoWeek week;
    private final Instant weekStart;
    private final Instant weekEnd;
    private final Instant createdAt;
    private WeekSnapshot snapshot;
    private ReviewNotes notes;
    private Instant completedAt;
    private Instant updatedAt;
    private long version;

    public WeeklyReview(
            UUID id,
            UUID userId,
            IsoWeek week,
            Instant weekStart,
            Instant weekEnd,
            WeekSnapshot snapshot,
            ReviewNotes notes,
            Instant completedAt,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = Objects.requireNonNull(id, "id");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.week = Objects.requireNonNull(week, "week");
        this.weekStart = Objects.requireNonNull(weekStart, "weekStart");
        this.weekEnd = Objects.requireNonNull(weekEnd, "weekEnd");
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.notes = Objects.requireNonNull(notes, "notes");
        this.completedAt = completedAt;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.version = version;
    }

    /** A new, open review of {@code week} with no notes. */
    public static WeeklyReview create(
            UUID id,
            UUID userId,
            IsoWeek week,
            Instant weekStart,
            Instant weekEnd,
            WeekSnapshot snapshot,
            Instant now) {
        return new WeeklyReview(id, userId, week, weekStart, weekEnd, snapshot, ReviewNotes.NONE, null, now, now, 0);
    }

    /**
     * Replaces the notes and the completion: {@code completed} sets {@code completedAt} (kept when already completed),
     * {@code false} clears it. False, and nothing changed, when both are already so.
     */
    public boolean edit(ReviewNotes next, boolean completed, Instant now) {
        Objects.requireNonNull(next, "next");
        if (notes.equals(next) && completed() == completed) {
            return false;
        }
        notes = next;
        if (!completed) {
            completedAt = null;
        } else if (completedAt == null) {
            completedAt = now;
        }
        updatedAt = now;
        return true;
    }

    /** Replaces the snapshot; a completed review is frozen ({@link WeeklyReviewCompletedException}). */
    public void recompute(WeekSnapshot next, Instant now) {
        if (completed()) {
            throw new WeeklyReviewCompletedException();
        }
        snapshot = Objects.requireNonNull(next, "next");
        updatedAt = now;
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    public boolean completed() {
        return completedAt != null;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public IsoWeek week() {
        return week;
    }

    public Instant weekStart() {
        return weekStart;
    }

    public Instant weekEnd() {
        return weekEnd;
    }

    public WeekSnapshot snapshot() {
        return snapshot;
    }

    public ReviewNotes notes() {
        return notes;
    }

    public Instant completedAt() {
        return completedAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
