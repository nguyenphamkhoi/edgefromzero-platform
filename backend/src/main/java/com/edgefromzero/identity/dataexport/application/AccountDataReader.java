package com.edgefromzero.identity.dataexport.application;

import java.util.Optional;
import java.util.UUID;

/** Reads the identity part of a member's export (tables of the identity schema only). */
public interface AccountDataReader {

    /** The account's data, and the avatar's storage key when there is one; empty when the account does not exist. */
    Optional<Read> read(UUID userId);

    record Read(AccountData data, String avatarKey) {}
}
