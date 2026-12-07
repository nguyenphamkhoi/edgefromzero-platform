package com.edgefromzero.identity.login.application;

import com.edgefromzero.identity.account.domain.EmailAddress;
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

    /** Empty for an unknown address, a {@code DELETED} account and an account without a password (OAuth only). */
    Optional<Credentialed> findByEmail(EmailAddress email);
}
