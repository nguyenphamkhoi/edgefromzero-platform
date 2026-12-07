package com.edgefromzero.identity.login.application;

import java.util.UUID;

/**
 * Whether a login must go through the second factor: true for an account with confirmed TOTP, any role (ADR 0008).
 * IDN-09, which owns the TOTP tables, replaces the bean of {@code LoginConfig}.
 */
public interface MfaRequirement {

    boolean requiredFor(UUID userId);
}
