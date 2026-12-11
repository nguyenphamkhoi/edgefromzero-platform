package com.edgefromzero.journal.mistake.application;

/** Thrown by the store when {@code mistakes_user_name_uq} refused a write. */
public class MistakeNameTakenException extends RuntimeException {

    public MistakeNameTakenException(Throwable cause) {
        super("The mistake name is taken", cause);
    }
}
