package com.edgefromzero.identity.accountchange.application;

import com.edgefromzero.identity.account.application.AccountConflictException;
import com.edgefromzero.identity.account.domain.AccountStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The account rows a password change or an email change reads and writes (tables {@code users}, {@code credentials}). */
public interface ChangeAccounts {

    /** A live (not deleted) account; {@code passwordHash} is null for an account without a credential (OAuth only). */
    record Subject(
            UUID id, String email, String handle, String displayName, AccountStatus status, String passwordHash) {

        @Override
        public String toString() {
            return "Subject[id=" + id + ", ***]";
        }
    }

    Optional<Subject> findLive(UUID id);

    /** Reads the live account under a row lock. */
    Optional<Subject> lockLive(UUID id);

    /** Replaces the stored hash of an existing credential and sets {@code changed_at}. */
    void replacePasswordHash(UUID id, String passwordHash, Instant now);

    /**
     * Sets the address (already normalised), marks it verified and sets the status; throws
     * {@link AccountConflictException} when another live account holds it.
     */
    void changeEmail(UUID id, String email, AccountStatus status, Instant now);
}
