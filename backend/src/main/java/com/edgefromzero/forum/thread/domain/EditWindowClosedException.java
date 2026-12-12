package com.edgefromzero.forum.thread.domain;

/**
 * The author's 24-hour edit window of a Thread or Reply is over (Phase 2 decision 36); answered as
 * {@code 409 EDIT_WINDOW_CLOSED}.
 */
public class EditWindowClosedException extends RuntimeException {

    public EditWindowClosedException() {
        super("The edit window is closed.");
    }
}
