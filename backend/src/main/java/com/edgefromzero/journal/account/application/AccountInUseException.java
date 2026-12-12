package com.edgefromzero.journal.account.application;

/** Thrown by the store when a foreign key of another journal table (a Trade) refused the delete of an account. */
public class AccountInUseException extends RuntimeException {

    public AccountInUseException(Throwable cause) {
        super("The account is in use", cause);
    }
}
