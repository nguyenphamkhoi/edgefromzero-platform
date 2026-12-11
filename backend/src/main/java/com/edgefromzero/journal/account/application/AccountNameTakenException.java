package com.edgefromzero.journal.account.application;

/** Thrown by the store when {@code trading_accounts_user_name_uq} refused a write. */
public class AccountNameTakenException extends RuntimeException {

    public AccountNameTakenException(Throwable cause) {
        super("The account name is taken", cause);
    }
}
