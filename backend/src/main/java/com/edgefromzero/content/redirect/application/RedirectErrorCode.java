package com.edgefromzero.content.redirect.application;

import com.edgefromzero.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** Error codes of slugs and redirects (CMS-06). */
public enum RedirectErrorCode implements ErrorCode {
    /** The Post's Slug still follows its title (never published): it is not changed with a Redirect. */
    SLUG_NOT_FROZEN(HttpStatus.CONFLICT),
    /** The Redirect would lead back to its own source (also a slug changed back to a path that redirects to it). */
    REDIRECT_LOOP(HttpStatus.CONFLICT),
    /** A Redirect from this path exists already (to another Post): delete it first. */
    REDIRECT_EXISTS(HttpStatus.CONFLICT),
    /** A Post holds the source path's Slug now, so a Redirect from it would hide the Post. */
    REDIRECT_FROM_IN_USE(HttpStatus.CONFLICT);

    private final HttpStatus status;

    RedirectErrorCode(HttpStatus status) {
        this.status = status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus status() {
        return status;
    }
}
