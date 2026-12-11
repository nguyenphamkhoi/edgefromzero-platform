package com.edgefromzero.forum.tag.application;

/** Thrown by the store when {@code tags_slug_uq} refused a write. */
public class TagSlugTakenException extends RuntimeException {

    public TagSlugTakenException(Throwable cause) {
        super("The tag slug is taken", cause);
    }
}
