package com.edgefromzero.identity.account.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** An email address, trimmed and lower-cased, at most 254 characters. The only form that is stored and compared. */
public record EmailAddress(String value) {

    public static final int MAX_LENGTH = 254;
    private static final int MAX_LOCAL_LENGTH = 64;
    private static final Pattern SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+$");

    public EmailAddress {
        if (value == null) {
            throw reject();
        }
        value = value.trim().toLowerCase(Locale.ROOT);
        if (value.length() > MAX_LENGTH || !SHAPE.matcher(value).matches() || value.indexOf('@') > MAX_LOCAL_LENGTH) {
            throw reject();
        }
    }

    private static RegistrationRejectedException reject() {
        return new RegistrationRejectedException(RegistrationProblem.EMAIL_INVALID, "Enter a valid email address.");
    }

    /** The address is personal data: never written to a log through {@code toString()}. */
    @Override
    public String toString() {
        return "EmailAddress[***]";
    }
}
