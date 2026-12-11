package com.edgefromzero.identity.account.application;

import com.edgefromzero.identity.account.domain.Account;
import com.edgefromzero.identity.account.domain.EmailAddress;
import java.util.Optional;
import java.util.UUID;

/** Persistence of accounts (tables {@code users}, {@code user_roles}, {@code credentials}). */
public interface AccountStore {

    /** A live (not deleted) account found by its address. */
    record ExistingAccount(UUID id, String displayName) {}

    Optional<ExistingAccount> findLiveByEmail(EmailAddress email);

    /** Stores the account, its roles and its password hash (null: no credential yet, the bootstrap Administrator); throws {@link AccountConflictException} on a duplicate. */
    void insert(Account account, String passwordHash);
}
