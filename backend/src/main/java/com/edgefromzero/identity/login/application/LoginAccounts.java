package com.edgefromzero.identity.login.application;

import com.edgefromzero.identity.account.domain.EmailAddress;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Reads the account a login names. */
public interface LoginAccounts {

    /** A live account that has a password credential. */
    record Credentialed(UUID id, String passwordHash) {

        @Override
        public String toString() {
            return "Credentialed[id=" + id + ", passwordHash=***]";
        }
    }

    /**
     * Empty for an unknown address, a {@code DELETED} account, an account whose deletion grace period is over
     * ({@code DELETION_SCHEDULED} with {@code deletion_due_at <= now}, IDN-13) and an account without a password (OAuth
     * only).
     */
    Optional<Credentialed> findByEmail(EmailAddress email, Instant now);
}
