package com.edgefromzero.notification.newsletter.application;

import java.util.UUID;

/** A confirmed Subscriber a Newsletter issue goes to (NTF-07). The address is never logged. */
public record ConfirmedSubscriber(UUID id, String email) {

    @Override
    public String toString() {
        return "ConfirmedSubscriber[id=" + id + "]";
    }
}
