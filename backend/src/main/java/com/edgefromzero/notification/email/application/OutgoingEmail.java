package com.edgefromzero.notification.email.application;

import java.util.Map;

/** One message for the {@link EmailSender}; the sender adds {@code From}. The address is personal data: never log it. */
public record OutgoingEmail(String to, String subject, String html, String text, Map<String, String> headers) {

    public OutgoingEmail {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    @Override
    public String toString() {
        return "OutgoingEmail[subject=" + subject + "]";
    }
}
