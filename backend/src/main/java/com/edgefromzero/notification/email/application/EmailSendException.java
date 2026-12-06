package com.edgefromzero.notification.email.application;

/** A send that failed. {@link #getMessage()} is safe to store: the exception class and the SMTP reply code, no address. */
public class EmailSendException extends RuntimeException {

    public EmailSendException(String safeDescription, Throwable cause) {
        super(safeDescription, cause);
    }
}
