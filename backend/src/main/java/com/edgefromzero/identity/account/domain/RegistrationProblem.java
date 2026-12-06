package com.edgefromzero.identity.account.domain;

/** Why a value of the registration was refused; the application layer maps each to an API error code. */
public enum RegistrationProblem {
    EMAIL_INVALID,
    DISPLAY_NAME_INVALID,
    HANDLE_INVALID,
    HANDLE_RESERVED,
    PASSWORD_TOO_WEAK,
    PASSWORD_TOO_LONG
}
