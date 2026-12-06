package com.edgefromzero.notification.email.application;

/** The port to the mail provider (ADR 0011): an SMTP adapter in production, a recording fake in tests. */
public interface EmailSender {

    /** Sends the message or throws {@link EmailSendException}. */
    void send(OutgoingEmail email);
}
