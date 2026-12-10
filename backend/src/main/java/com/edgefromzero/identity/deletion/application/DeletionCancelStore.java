package com.edgefromzero.identity.deletion.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The two statements a login needs to cancel a scheduled deletion (table {@code users}); the caller's transaction. */
public interface DeletionCancelStore {

    /**
     * One conditional {@code UPDATE}: {@code DELETION_SCHEDULED} with {@code deletion_due_at > now} goes back to
     * {@code ACTIVE} (address verified) or {@code PENDING_VERIFICATION}, and the due date is cleared. Returns the
     * account's handle when a row changed, empty otherwise.
     */
    Optional<String> cancelScheduled(UUID userId, Instant now);

    /** The account is {@code DELETED}, or its grace period is over ({@code deletion_due_at <= now}). */
    boolean graceOver(UUID userId, Instant now);
}
