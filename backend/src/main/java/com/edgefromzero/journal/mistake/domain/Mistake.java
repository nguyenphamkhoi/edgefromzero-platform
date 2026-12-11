package com.edgefromzero.journal.mistake.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A Mistake of a Member's taxonomy, owned by {@code userId} and seen by nobody else. A default (copied from the default
 * list, {@code seedKey} set) is edited, retired and merged like a custom one (Phase 3 plan, decision 6). A retired
 * Mistake stays on the Trades that have it but cannot be added anew; a merged one is retired for good and points at the
 * Mistake it was merged into (decision 21).
 */
public final class Mistake {

    private final UUID id;
    private final UUID userId;
    private final String seedKey;
    private final Instant createdAt;
    private MistakeDetails details;
    private boolean retired;
    private UUID mergedIntoId;
    private Instant updatedAt;

    public Mistake(
            UUID id,
            UUID userId,
            MistakeDetails details,
            String seedKey,
            boolean retired,
            UUID mergedIntoId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.userId = userId;
        this.details = details;
        this.seedKey = seedKey;
        this.retired = retired;
        this.mergedIntoId = mergedIntoId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /** A new, active custom Mistake of {@code userId}. */
    public static Mistake create(UUID id, UUID userId, MistakeDetails details, Instant now) {
        return new Mistake(id, userId, details, null, false, null, now, now);
    }

    /** The member's own, active copy of a default. */
    public static Mistake fromDefault(UUID id, UUID userId, DefaultMistake entry, Instant now) {
        return new Mistake(
                id, userId, new MistakeDetails(entry.group(), entry.name()), entry.seedKey(), false, null, now, now);
    }

    /**
     * Replaces group, name and the retired flag; false (and nothing changed) when all three are already so. A merged
     * Mistake may be renamed or regrouped but not made active again ({@link MistakeMergedException}).
     */
    public boolean edit(MistakeDetails next, boolean nextRetired, Instant now) {
        if (mergedIntoId != null && !nextRetired) {
            throw new MistakeMergedException();
        }
        if (details.equals(next) && retired == nextRetired) {
            return false;
        }
        details = next;
        retired = nextRetired;
        updatedAt = now;
        return true;
    }

    /**
     * Retires this Mistake as merged into {@code target}: both the same member's, different and active, else
     * {@link MistakeMergeInvalidException}. Moving the Trades' rows is the store's part, in the same transaction.
     */
    public void mergeInto(Mistake target, Instant now) {
        if (target.id.equals(id) || !target.userId.equals(userId) || retired || target.retired) {
            throw new MistakeMergeInvalidException();
        }
        retired = true;
        mergedIntoId = target.id;
        updatedAt = now;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public MistakeDetails details() {
        return details;
    }

    /** The default this Mistake was copied from, or null for a custom one. */
    public String seedKey() {
        return seedKey;
    }

    public boolean isDefault() {
        return seedKey != null;
    }

    public boolean retired() {
        return retired;
    }

    /** The Mistake this one was merged into, or null. */
    public UUID mergedIntoId() {
        return mergedIntoId;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
