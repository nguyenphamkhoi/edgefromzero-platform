package com.edgefromzero.identity.oauth.application;

/** A unique constraint of {@code oauth_links} refused an insert: another request linked the same login first. */
public class OAuthConflictException extends RuntimeException {

    public OAuthConflictException(Throwable cause) {
        super("This provider login is already linked", cause);
    }
}
