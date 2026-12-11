package com.edgefromzero.journal.setup.application;

/** Thrown by the store when {@code trades_setup_fk} refused the deletion of a Setup a Trade uses. */
public class SetupInUseException extends RuntimeException {

    public SetupInUseException(Throwable cause) {
        super("The setup is used by a trade", cause);
    }
}
