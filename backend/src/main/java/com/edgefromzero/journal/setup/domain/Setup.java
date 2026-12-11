package com.edgefromzero.journal.setup.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * A Setup: one entry of a Member's playbook, owned by {@code userId} and seen by nobody else. A new Setup is active;
 * retiring it ({@code active = false}) keeps it on its Trades and in analytics but out of pickers, and it can be made
 * active again.
 */
public final class Setup {

    private final UUID id;
    private final UUID userId;
    private final Instant createdAt;
    private SetupDetails details;
    private boolean active;
    private Instant updatedAt;
    private long version;

    public Setup(
            UUID id,
            UUID userId,
            SetupDetails details,
            boolean active,
            Instant createdAt,
            Instant updatedAt,
            long version) {
        this.id = id;
        this.userId = userId;
        this.details = details;
        this.active = active;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    /** A new, active Setup of {@code userId}. */
    public static Setup create(UUID id, UUID userId, SetupDetails details, Instant now) {
        return new Setup(id, userId, details, true, now, now, 0);
    }

    /** Replaces the editable fields and the active flag; false (and nothing changed) when both are already so. */
    public boolean edit(SetupDetails next, boolean nextActive, Instant now) {
        if (details.equals(next) && active == nextActive) {
            return false;
        }
        details = next;
        active = nextActive;
        updatedAt = now;
        return true;
    }

    /** The stored version after a successful update. */
    public void stored() {
        version++;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public SetupDetails details() {
        return details;
    }

    public boolean active() {
        return active;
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
