package com.edgefromzero.identity.emailverification.application;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.EmailAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The account rows email verification reads and changes (table {@code users}). */
public interface VerificationAccounts {

    /** An account that still waits for its verification. */
    record PendingAccount(UUID id, String displayName) {}

    Optional<PendingAccount> findPendingByEmail(EmailAddress email);

    /** The status of a live (not deleted) account, read under a row lock. */
    Optional<AccountStatus> lockLiveStatus(UUID id);

    /** Sets {@code email_verified_at} (kept if already set) and the new status. */
    void markVerified(UUID id, AccountStatus status, Instant now);
}
