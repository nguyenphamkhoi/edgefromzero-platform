package com.edgefromzero.identity.account.domain;

import java.util.regex.Pattern;

/** A member's public name: 3 to 20 of {@code [a-z0-9_]}, not reserved. Not normalised: "Bob" is invalid, not "bob". */
public record Handle(String value) {

    private static final Pattern SHAPE = Pattern.compile("[a-z0-9_]{3,20}");

    public Handle {
        if (value == null || !SHAPE.matcher(value).matches()) {
            throw new RegistrationRejectedException(
                    RegistrationProblem.HANDLE_INVALID,
                    "The handle must be 3 to 20 lower-case letters, numbers or underscores.");
        }
        if (ReservedHandles.isReserved(value)) {
            throw new RegistrationRejectedException(RegistrationProblem.HANDLE_RESERVED, "This handle is reserved.");
        }
    }
}
