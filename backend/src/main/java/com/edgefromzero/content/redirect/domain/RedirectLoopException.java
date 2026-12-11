package com.edgefromzero.content.redirect.domain;

/** A Redirect would lead back to its own source; answered as {@code 409 REDIRECT_LOOP}. */
public class RedirectLoopException extends RuntimeException {

    public RedirectLoopException(RedirectPath from) {
        super("A redirect from " + from + " would lead back to " + from + ".");
    }
}
