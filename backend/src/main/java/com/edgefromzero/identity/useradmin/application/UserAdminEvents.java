package com.edgefromzero.identity.useradmin.application;

/** Audit actions of user management (ARCHITECTURE 7.3). */
public final class UserAdminEvents {

    public static final String AUDIT_VERIFICATION_RESENT = "user.verification-resent";
    public static final String AUDIT_TOTP_RESET = "user.totp-reset";
    public static final String AUDIT_ALL_SESSIONS_REVOKED = "session.all-revoked";

    private UserAdminEvents() {}
}
