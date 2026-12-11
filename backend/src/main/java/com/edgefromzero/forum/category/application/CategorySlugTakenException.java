package com.edgefromzero.forum.category.application;

/** Thrown by the store when {@code categories_slug_uq} refused a write. */
public class CategorySlugTakenException extends RuntimeException {

    public CategorySlugTakenException(Throwable cause) {
        super("The category slug is taken", cause);
    }
}
