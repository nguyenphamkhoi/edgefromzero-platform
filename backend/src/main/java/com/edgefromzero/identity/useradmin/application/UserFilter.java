package com.edgefromzero.identity.useradmin.application;

import com.edgefromzero.identity.account.domain.AccountStatus;
import com.edgefromzero.identity.account.domain.Role;

/**
 * The account search filters, all optional and combined with AND. {@code q} is lower-cased and at least two characters;
 * without {@code status} the {@code DELETED} accounts are left out.
 */
public record UserFilter(String q, Role role, AccountStatus status, ActiveSanction sanction) {

    /** An active sanction of this kind (a ban or a mute). */
    public enum ActiveSanction {
        BANNED,
        MUTED
    }
}
