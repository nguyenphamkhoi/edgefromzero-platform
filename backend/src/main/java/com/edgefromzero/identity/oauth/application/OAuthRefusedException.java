package com.edgefromzero.identity.oauth.application;

/**
 * The sign-in cannot go on. The reason is for the log only: the browser gets the same {@code OAUTH_FAILED}, so nothing
 * tells whether an address has an account. The one exception is {@link Reason#REGISTRATION_CLOSED} (ADM-05), which the
 * browser is told, so the page can say why no account was made.
 */
public class OAuthRefusedException extends RuntimeException {

    public enum Reason {
        EMAIL_MISSING_OR_UNVERIFIED,
        ACCOUNT_DELETED,
        ACCOUNT_BANNED,
        PROVIDER_ERROR,
        /** The login would create an account while the site setting {@code registration.open} is off. */
        REGISTRATION_CLOSED
    }

    private final transient Reason reason;

    public OAuthRefusedException(Reason reason) {
        super("OAuth sign-in refused: " + reason);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
