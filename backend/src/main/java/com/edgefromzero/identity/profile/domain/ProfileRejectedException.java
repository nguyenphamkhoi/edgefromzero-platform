package com.edgefromzero.identity.profile.domain;

/** A profile value broke its rule; the message is safe to show to the member. */
public class ProfileRejectedException extends RuntimeException {

    public ProfileRejectedException(String message) {
        super(message);
    }
}
