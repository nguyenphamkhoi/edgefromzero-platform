package com.edgefromzero.identity.account.domain;

/** A password has 10 to 128 characters and is not in the common-password list. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 10;
    public static final int MAX_LENGTH = 128;

    private final CommonPasswords common;

    public PasswordPolicy(CommonPasswords common) {
        this.common = common;
    }

    /** Throws {@link RegistrationRejectedException} ({@code PASSWORD_TOO_WEAK} or {@code PASSWORD_TOO_LONG}). */
    public void check(String password) {
        if (password == null || password.length() < MIN_LENGTH || common.contains(password)) {
            throw new RegistrationRejectedException(
                    RegistrationProblem.PASSWORD_TOO_WEAK,
                    "The password must have at least 10 characters and must not be a common password.");
        }
        if (password.length() > MAX_LENGTH) {
            throw new RegistrationRejectedException(
                    RegistrationProblem.PASSWORD_TOO_LONG, "The password must have at most 128 characters.");
        }
    }
}
