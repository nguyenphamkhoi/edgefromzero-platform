package com.edgefromzero.journal.importing.domain;

/** An Import batch that is already undone is undone again (decision 15). */
public final class ImportAlreadyUndoneException extends RuntimeException {

    public ImportAlreadyUndoneException() {
        super("This import is already undone.");
    }
}
