package com.edgefromzero.journal.setup.application;

/** Thrown by the store when {@code setups_user_name_uq} refused a write. */
public class SetupNameTakenException extends RuntimeException {

    public SetupNameTakenException(Throwable cause) {
        super("The setup name is taken", cause);
    }
}
