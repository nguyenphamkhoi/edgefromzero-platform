package com.edgefromzero.identity.oauth.application;

/**
 * The sign-in cannot go on. The reason is for the log only: the browser always gets the same {@code OAUTH_FAILED}, so
 * nothing tells whether an address has an account.
 */
public class OAuthRefusedException extends RuntimeException {

    public enum Reason {
        EMAIL_MISSING_OR_UNVERIFIED,
        ACCOUNT_DELETED,
        ACCOUNT_BANNED,
        PROVIDER_ERROR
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
