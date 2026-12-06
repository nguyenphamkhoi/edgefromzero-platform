package com.edgefromzero.identity.onetimetoken.domain;

/** What a single-use token may be used for ({@code identity.one_time_tokens.purpose}). */
public enum TokenPurpose {
    VERIFY_EMAIL,
    RESET_PASSWORD,
    CHANGE_EMAIL,
    MFA_TICKET,
    EXPORT_DOWNLOAD,
    INVITATION
}
