package com.edgefromzero.identity.account.domain;

/** A role of the {@code identity.user_roles} table; permissions are derived from roles (IDN-10). */
public enum Role {
    ADMIN,
    MODERATOR,
    AUTHOR,
    MEMBER
}
