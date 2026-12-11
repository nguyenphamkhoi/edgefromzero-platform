package com.edgefromzero.journal.account.domain;

/** A field of a Trading account breaks a rule; answered as {@code 400 VALIDATION_FAILED}. */
public class AccountRejectedException extends RuntimeException {

    public AccountRejectedException(String message) {
        super(message);
    }
}
