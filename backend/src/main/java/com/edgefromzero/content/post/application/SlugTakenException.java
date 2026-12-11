package com.edgefromzero.content.post.application;

/** Thrown by the store when {@code posts_slug_uq} refused a write. */
public class SlugTakenException extends RuntimeException {

    public SlugTakenException(Throwable cause) {
        super("The slug is taken", cause);
    }
}
