package com.edgefromzero.identity.account.application;

import java.util.Locale;

/** A unique constraint of {@code identity.users} refused an insert: another account has the email or the handle. */
public class AccountConflictException extends RuntimeException {

    /** The value that is already taken. */
    public enum Field {
        EMAIL,
        HANDLE
    }

    private final transient Field field;

    public AccountConflictException(Field field, Throwable cause) {
        super("An account with this " + field.name().toLowerCase(Locale.ROOT) + " exists", cause);
        this.field = field;
    }

    public Field field() {
        return field;
    }
}
