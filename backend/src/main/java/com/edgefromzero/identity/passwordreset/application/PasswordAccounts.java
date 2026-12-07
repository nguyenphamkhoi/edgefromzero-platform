package com.edgefromzero.identity.passwordreset.application;

import com.edgefromzero.identity.account.domain.AccountStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The account rows a password reset or an invitation changes (tables {@code users}, {@code credentials}). */
public interface PasswordAccounts {

    /** A live (not deleted) account. */
    record LiveAccount(UUID id, String email, String handle, AccountStatus status) {}

    /** Reads the live account under a row lock. */
    Optional<LiveAccount> lockLive(UUID id);

    /**
     * Stores the password hash (inserts or replaces the credential, sets {@code changed_at}), sets the new status and
     * keeps or sets {@code email_verified_at}.
     */
    void setPassword(UUID id, String passwordHash, AccountStatus status, Instant now);
}
