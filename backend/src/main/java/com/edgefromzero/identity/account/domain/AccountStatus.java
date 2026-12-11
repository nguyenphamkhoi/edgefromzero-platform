package com.edgefromzero.identity.account.domain;

/** Where an account stands. A ban is not a status: it is a sanction (plan decision 18). */
public enum AccountStatus {
    PENDING_VERIFICATION,
    ACTIVE,
    DELETION_SCHEDULED,
    DELETED;

    /** The status after the Member opened the verification link: only a pending account becomes active. */
    public AccountStatus afterEmailVerified() {
        return this == PENDING_VERIFICATION ? ACTIVE : this;
    }
}
