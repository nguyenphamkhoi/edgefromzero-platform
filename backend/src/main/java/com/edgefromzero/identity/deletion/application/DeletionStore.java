package com.edgefromzero.identity.deletion.application;

import com.edgefromzero.identity.account.domain.AccountStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence of the deletion request and of the job (tables of the identity schema); the caller's transaction. */
public interface DeletionStore {

    /** A live account read under a row lock; {@code email} and {@code timeZone} are personal data. */
    record LockedAccount(
            UUID id,
            String email,
            String handle,
            String displayName,
            String timeZone,
            AccountStatus status,
            Instant deletionDueAt) {

        @Override
        public String toString() {
            return "LockedAccount[id=" + id + ", ***]";
        }
    }

    /** What the job needs about an account it took; the avatar key is a file to delete after the commit. */
    record Due(UUID id, String email, String avatarKey) {

        @Override
        public String toString() {
            return "Due[id=" + id + "]";
        }
    }

    /** Reads the live ({@code <> DELETED}) account {@code FOR UPDATE}. */
    Optional<LockedAccount> lockLive(UUID id);

    /** When the session was created, if it belongs to the account and is not revoked. */
    Optional<Instant> liveSessionCreatedAt(UUID userId, UUID sessionId);

    /** Sets {@code DELETION_SCHEDULED} and the due date. */
    void schedule(UUID id, Instant dueAt, Instant now);

    /**
     * The oldest account with {@code status = 'DELETION_SCHEDULED' AND deletion_due_at <= now}, taken
     * {@code FOR UPDATE SKIP LOCKED}: the status is checked under the lock, a row another worker holds is skipped.
     */
    Optional<Due> claimNextDue(Instant now);

    /** Anonymises the {@code users} row (plan decision 24) and sets {@code DELETED}. */
    void anonymise(UUID id, Instant now);

    /** Deletes every other identity row of the account; returns the keys of the export files (to delete after commit). */
    List<String> deleteAccountRows(UUID id, String email);
}
